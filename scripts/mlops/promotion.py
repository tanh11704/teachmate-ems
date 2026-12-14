"""Review offline BAKT/IRT candidates and download the approved internal bundle."""

import argparse
import json
import os
import re
import sqlite3
from contextlib import closing, contextmanager
from datetime import UTC, datetime, timedelta
from pathlib import Path
from tempfile import gettempdir
from urllib.parse import urlsplit

from mlflow import MlflowClient, get_tracking_uri
from mlflow.exceptions import MlflowException
from mlflow.utils.credentials import get_default_host_creds
from mlflow.utils.rest_utils import http_request

from scripts.mlops.promotion_policy import (
    POLICY_PATH,
    compare,
    load_policy,
    training_metrics,
    utc_time,
)
from scripts.mlops.tracking import (
    MODEL_NAMES,
    SHA256,
    _copy_bundle,
    source_run,
    verified_bundle,
)

ALIAS = "approved-internal"
AUDIT_PREFIX = "promotion."
GUARD_HEADER = "X-TeachMate-MLflow-Guard"
AUDIT_TIME_FORMAT = "%Y%m%dT%H%M%S%fZ"


@contextmanager
def _local_lock():
    # The registry lives on the same host as this CLI. Serialize supported CLI
    # commands across processes, including alias changes and retries.
    lock_file = Path(gettempdir()) / "teachmate-mlflow-promotion.sqlite3"
    with closing(sqlite3.connect(lock_file, timeout=30)) as lock:
        lock.execute("BEGIN IMMEDIATE")
        yield


def _authenticated_user(uri: str) -> dict:
    endpoint = urlsplit(uri)
    if (
        endpoint.scheme not in ("http", "https")
        or endpoint.hostname not in ("localhost", "127.0.0.1", "::1")
        or endpoint.username is not None
    ):
        raise ValueError("Lệnh duyệt chỉ dùng tracking server MLflow cục bộ.")

    creds = get_default_host_creds(uri)
    if not creds.username or not creds.password or creds.token or creds.auth or creds.aws_sigv4:
        raise ValueError("Cần tài khoản basic-auth của MLflow.")
    response = http_request(
        creds,
        "/api/2.0/mlflow/users/current",
        "GET",
        allow_redirects=False,
        max_retries=0,
    )
    with response:
        if response.status_code != 200 or response.headers.get(GUARD_HEADER) != "1":
            raise ValueError("Không xác thực được với basic-auth của registry nghiên cứu.")
        user = response.json().get("user")
        if not isinstance(user, dict) or user.get("username") != creds.username:
            raise ValueError("Không xác thực được danh tính MLflow.")
    return user


def _approval_actor(uri: str) -> str:
    actor = _authenticated_user(uri)
    allowed = {name.strip() for name in os.getenv("TEACHMATE_MLFLOW_APPROVERS", "").split(",")}
    if actor.get("is_admin") is not True or actor["username"] not in allowed:
        raise ValueError("Chỉ System Admin trong danh sách người duyệt được thực hiện thao tác.")
    return actor["username"]


def _alias(client, name):
    try:
        return client.get_model_version_by_alias(name, ALIAS)
    except MlflowException as error:
        # Use the model's alias list to distinguish an absent alias from
        # unrelated invalid requests without depending on MLflow's error text.
        if error.error_code not in (
            "RESOURCE_DOES_NOT_EXIST",
            "INVALID_PARAMETER_VALUE",
        ):
            raise
        if ALIAS in client.get_registered_model(name).aliases:
            raise
        return None


def parse_audit(key: str, value: str, candidate) -> tuple[datetime, dict]:
    stamp = datetime.strptime(key.removeprefix(AUDIT_PREFIX), AUDIT_TIME_FORMAT)
    stamp = stamp.replace(tzinfo=UTC)
    record = json.loads(value)
    if (
        not isinstance(record, dict)
        or AUDIT_PREFIX + stamp.strftime(AUDIT_TIME_FORMAT) != key
        or utc_time(record.get("occurred_at")) != stamp
        or record.get("version") != str(candidate.version)
        or record.get("model") != candidate.name
        or (record.get("run_id") or None) != (candidate.run_id or None)
        or record.get("action") not in ("approved", "denied", "revoked")
        or not isinstance(record.get("reviewer"), str)
        or not isinstance(record.get("policy_version"), str)
        or not isinstance(record.get("policy_sha256"), str)
        or not SHA256.fullmatch(record["policy_sha256"])
        or not isinstance(record.get("metrics"), list)
        or (record["action"] != "approved" and not record.get("reason"))
    ):
        raise ValueError("Bản ghi duyệt không hợp lệ.")
    return stamp, record


def _history(client, name):
    timestamps = []
    transitions = []
    page_token = None
    while True:
        page = client.search_model_versions(f"name = '{name}'", page_token=page_token)
        for candidate in page:
            for key, value in candidate.tags.items():
                if not key.startswith(AUDIT_PREFIX):
                    continue
                try:
                    stamp, record = parse_audit(key, value, candidate)
                except (TypeError, ValueError) as error:
                    raise ValueError("Lịch sử duyệt của registry không hợp lệ.") from error
                timestamps.append(stamp)
                if record["action"] in ("approved", "revoked"):
                    transitions.append((stamp, record))
        page_token = page.token
        if not page_token:
            break
    latest = max(transitions, default=(None, None), key=lambda entry: entry[0])[1]
    return latest, max(timestamps, default=datetime.min.replace(tzinfo=UTC))


def _audit(client, version, record, last_stamp):
    now = max(datetime.now(UTC), last_stamp + timedelta(microseconds=1))
    key = AUDIT_PREFIX + now.strftime(AUDIT_TIME_FORMAT)
    value = {
        **record,
        "occurred_at": now.isoformat(timespec="microseconds").replace("+00:00", "Z"),
    }
    client.set_model_version_tag(
        version.name,
        version.version,
        key,
        json.dumps(value, ensure_ascii=False, allow_nan=False),
    )


def _record(
    candidate,
    actor,
    policy,
    previous,
    action,
    gate_result,
    metrics,
    reason,
    creator=None,
):
    return {
        "model": candidate.name,
        "version": str(candidate.version),
        "previous_version": str(previous.version) if previous is not None else None,
        "run_id": candidate.run_id,
        "run_creator": creator,
        "action": action,
        "reviewer": actor,
        "policy_version": policy.version,
        "policy_sha256": policy.sha256,
        "gate_result": gate_result,
        "metrics": metrics,
        "reason": reason,
    }


def _valid_approval(record, candidate, run, evidence) -> bool:
    if not record:
        return False
    metrics = record.get("metrics")
    reviewer = record.get("reviewer")
    digest = record.get("policy_sha256")
    if not (
        record.get("action") == "approved"
        and record.get("gate_result") == "passed"
        and record.get("version") == str(candidate.version)
        and record.get("run_id") == run.info.run_id
        and record.get("run_creator") == run.info.user_id
        and isinstance(reviewer, str)
        and reviewer
        and reviewer != run.info.user_id
        and isinstance(digest, str)
        and SHA256.fullmatch(digest)
        and record.get("policy_version")
        and isinstance(metrics, list)
        and metrics
    ):
        return False
    try:
        return all(
            item["passed"] is True
            and item["direction"] in (">=", "<=")
            and compare(item, evidence.get(item["metric"])) == item
            for item in metrics
        )
    except (KeyError, TypeError, ValueError):
        return False


def _client(uri: str) -> MlflowClient:
    return MlflowClient(tracking_uri=uri, registry_uri=uri)


def promote(uri: str, family: str, version: str, *, policy_path: Path = POLICY_PATH) -> bool:
    """Return whether the alias changed. A retry of an approved version is a no-op."""
    actor = _approval_actor(uri)
    name = MODEL_NAMES[family]
    client = _client(uri)
    with _local_lock():
        candidate = client.get_model_version(name, version)
        current = _alias(client, name)
        latest, last_stamp = _history(client, name)
        if current is not None and str(current.version) == str(candidate.version):
            run = source_run(client, candidate, for_approval=True)
            if run.info.user_id == actor:
                raise ValueError("Người duyệt phải khác người tạo run nguồn.")
            with verified_bundle(client, run) as archive:
                if not _valid_approval(latest, candidate, run, training_metrics(archive, family, run)):
                    raise ValueError("Alias thiếu chứng nhận duyệt hợp lệ. Hãy gỡ alias trước khi duyệt.")
            return False

        policy = load_policy(family, policy_path)
        metrics = []
        creator = None
        try:
            rules = policy.conditions(family)
            run = source_run(client, candidate, for_approval=True)
            creator = run.info.user_id
            if not creator or creator == "unknown" or candidate.tags.get("lifecycle") != "candidate":
                raise ValueError("Phiên bản thiếu thông tin ứng viên hoặc người tạo run.")
            if creator == actor:
                raise ValueError("Người duyệt phải khác người tạo run nguồn.")
            with verified_bundle(client, run) as archive:
                evidence = training_metrics(archive, family, run)
            metrics = [compare(rule, evidence.get(rule["metric"])) for rule in rules]
            if any(not metric["passed"] for metric in metrics):
                failed = ", ".join(item["metric"] for item in metrics if not item["passed"])
                raise ValueError(f"Metric thiếu, không hữu hạn hoặc không đạt ngưỡng ({failed}).")
        except ValueError as error:
            _audit(
                client,
                candidate,
                _record(
                    candidate,
                    actor,
                    policy,
                    current,
                    "denied",
                    "failed",
                    metrics,
                    str(error),
                    creator,
                ),
                last_stamp,
            )
            raise

        record = _record(
            candidate,
            actor,
            policy,
            current,
            "approved",
            "passed",
            metrics,
            None,
            creator,
        )
        # Persist the decision first. If the second request fails, the alias and
        # last decision disagree and downloads fail closed. A retry reuses it.
        if latest is None or any(latest.get(key) != value for key, value in record.items()):
            _audit(client, candidate, record, last_stamp)
        client.set_registered_model_alias(name, ALIAS, candidate.version)
        return True


def revoke(uri: str, family: str, reason: str, *, policy_path: Path = POLICY_PATH) -> bool:
    actor = _approval_actor(uri)
    reason = reason.strip()
    if not reason or len(reason) > 1000:
        raise ValueError("Cần lý do gỡ duyệt dài từ 1 đến 1000 ký tự.")
    name = MODEL_NAMES[family]
    client = _client(uri)
    with _local_lock():
        current = _alias(client, name)
        if current is None:
            return False
        policy = load_policy(family, policy_path)
        latest, last_stamp = _history(client, name)
        record = _record(current, actor, policy, current, "revoked", "not_applicable", [], reason)
        if latest is None or any(latest.get(key) != value for key, value in record.items()):
            _audit(client, current, record, last_stamp)
        client.delete_registered_model_alias(name, ALIAS)
        return True


def download_approved(uri: str, family: str, destination: Path) -> Path:
    _authenticated_user(uri)
    name = MODEL_NAMES[family]
    client = _client(uri)
    with _local_lock():
        candidate = _alias(client, name)
        if candidate is None:
            raise ValueError("Họ mô hình chưa có phiên bản được duyệt nội bộ.")
        run = source_run(client, candidate, for_approval=True)
        latest, _ = _history(client, name)
        with verified_bundle(client, run) as archive:
            evidence = training_metrics(archive, family, run)
            if not _valid_approval(latest, candidate, run, evidence):
                raise ValueError("Alias thiếu chứng nhận duyệt hợp lệ.")
            return _copy_bundle(archive, destination)


def main() -> int:
    parser = argparse.ArgumentParser(description="Duyệt nội bộ mô hình BAKT hoặc IRT.")
    commands = parser.add_subparsers(dest="action", required=True)
    approval = commands.add_parser("promote")
    approval.add_argument("version")
    removal = commands.add_parser("revoke")
    removal.add_argument("--reason", required=True)
    download = commands.add_parser("download-approved")
    download.add_argument("destination", type=Path)
    for command in (approval, removal, download):
        command.add_argument("--family", required=True, choices=tuple(MODEL_NAMES))
    args = parser.parse_args()
    uri = get_tracking_uri()
    try:
        if args.action == "promote":
            if not re.fullmatch(r"[1-9][0-9]*", args.version):
                raise ValueError("Cần số phiên bản registry hợp lệ.")
            changed = promote(uri, args.family, args.version)
            print("Đã duyệt nội bộ." if changed else "Phiên bản đã được duyệt nội bộ.")
        elif args.action == "revoke":
            changed = revoke(uri, args.family, args.reason)
            print("Đã gỡ duyệt." if changed else "Họ mô hình chưa có alias nội bộ.")
        else:
            download_approved(uri, args.family, args.destination)
            print("Đã tải artifact của phiên bản được duyệt nội bộ.")
    except ValueError as error:
        parser.exit(1, f"{error}\n")
    except (MlflowException, OSError, sqlite3.Error):
        parser.exit(
            1,
            "Thao tác MLflow không hoàn tất. Kiểm tra quyền, kết nối và trạng thái alias.\n",
        )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
