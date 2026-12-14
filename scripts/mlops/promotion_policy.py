"""Versioned offline metric rules for internal research approvals."""

import hashlib
import json
import math
from dataclasses import dataclass
from datetime import UTC, datetime
from pathlib import Path
from sys import float_info
from zipfile import BadZipFile, ZipFile

POLICY_PATH = Path(__file__).with_name("promotion-policy.json")
DIRECTIONS = {
    "auc": ">=",
    "accuracy": ">=",
    "f1": ">=",
    "log_loss": "<=",
    "brier": "<=",
    "ece": "<=",
}


def finite_number(value) -> bool:
    try:
        return type(value) in (int, float) and math.isfinite(value)
    except OverflowError:
        return False


def utc_time(value) -> datetime:
    if not isinstance(value, str):
        raise ValueError("Thiếu thời điểm UTC.")
    timestamp = datetime.fromisoformat(value)
    if timestamp.tzinfo is None or timestamp.utcoffset() != UTC.utcoffset(None):
        raise ValueError("Thời điểm phải dùng UTC.")
    return timestamp


def _unique_object(pairs):
    result = dict(pairs)
    if len(result) != len(pairs):
        raise ValueError("Policy có trường trùng lặp.")
    return result


def _text(value) -> bool:
    return isinstance(value, str) and bool(value.strip())


@dataclass(frozen=True)
class Policy:
    data: dict
    sha256: str

    @property
    def version(self) -> str:
        return self.data["policy_version"]

    def conditions(self, family: str) -> list[dict]:
        if self.data.get("status") != "approved":
            raise ValueError("Policy của họ mô hình chưa được Research và PO duyệt.")
        approvers = self.data.get("approved_by")
        if not (
            isinstance(approvers, dict)
            and all(_text(approvers.get(role)) for role in ("research", "po"))
            and _text(self.data.get("decision_ref"))
        ):
            raise ValueError("Policy thiếu người duyệt Research, PO hoặc mã quyết định.")
        try:
            utc_time(self.data.get("approved_at"))
        except ValueError as error:
            raise ValueError("Policy thiếu thời điểm duyệt UTC hợp lệ.") from error
        rules = self.data.get("conditions")
        if not isinstance(rules, list) or not rules:
            raise ValueError("Policy phải công bố ít nhất một điều kiện metric.")
        seen = set()
        for rule in rules:
            if not isinstance(rule, dict) or set(rule) != {"metric", "direction", "threshold"}:
                raise ValueError("Điều kiện metric trong policy không hợp lệ.")
            metric, direction, threshold = rule["metric"], rule["direction"], rule["threshold"]
            if (
                not _text(metric)
                or metric != metric.strip()
                or metric in seen
                or direction not in (">=", "<=")
                or not finite_number(threshold)
                or (metric in DIRECTIONS and direction != DIRECTIONS[metric])
                or (family == "bakt" and metric not in DIRECTIONS)
            ):
                raise ValueError("Tên, chiều so sánh hoặc ngưỡng metric trong policy không hợp lệ.")
            seen.add(metric)
        return rules


def load_policy(family: str, path: Path = POLICY_PATH) -> Policy:
    try:
        content = path.read_bytes()
        data = json.loads(content, object_pairs_hook=_unique_object)[family]
        if not isinstance(data, dict) or not _text(data.get("policy_version")):
            raise ValueError("Thiếu phiên bản policy.")
    except (OSError, TypeError, KeyError, ValueError) as error:
        raise ValueError("Không đọc được policy có phiên bản cho họ mô hình.") from error
    return Policy(data, hashlib.sha256(content).hexdigest())


def compare(rule: dict, value) -> dict:
    # MLflow's SQL store maps infinities to these two sentinel values.
    valid = finite_number(value) and abs(value) != float_info.max
    threshold = rule["threshold"]
    passed = valid and (value >= threshold if rule["direction"] == ">=" else value <= threshold)
    return {**rule, "value": value if valid else None, "passed": passed}


def require_training_gate(family: str, metrics: dict) -> None:
    if family == "irt" and metrics.get("quality_gate_passed") != 1:
        raise ValueError("Thiếu kết quả đạt quality gate hiệu chỉnh IRT (TM-93).")


def training_metrics(archive: Path, family: str, run) -> dict:
    """Read gate evidence from a bundle whose checksum the caller has verified."""
    try:
        with ZipFile(archive) as bundle:
            metrics = json.loads(bundle.read("metrics.json"), object_pairs_hook=_unique_object)
    except (BadZipFile, KeyError, OSError, ValueError) as error:
        raise ValueError("Artifact thiếu tệp metric huấn luyện hợp lệ.") from error
    if not isinstance(metrics, dict) or not metrics or not all(map(finite_number, metrics.values())):
        raise ValueError("Artifact thiếu metric hữu hạn.")
    if metrics != run.data.metrics:
        raise ValueError("Metric của run không khớp với artifact đã kiểm tra checksum.")
    require_training_gate(family, metrics)
    if family == "irt":
        params = run.data.params
        require_irt_report(
            archive, params.get("gate_policy_version") or params.get("training.gate_policy_version")
        )
    return metrics


def require_irt_report(archive: Path, gate_policy_version: str | None) -> None:
    try:
        with ZipFile(archive) as bundle:
            report = json.loads(bundle.read("model/calibration.json"))
        gate = report["qualityGate"]
        if (
            not gate_policy_version
            or report["gatePolicyVersion"] != gate_policy_version
            or gate["status"] != "PASSED"
            or gate["eligibleItemCount"] <= 0
            or gate["ineligibleItemCount"] != 0
        ):
            raise ValueError
    except (BadZipFile, KeyError, TypeError, ValueError) as error:
        raise ValueError("Artifact chưa xác nhận quality gate hiệu chỉnh IRT (TM-93).") from error
