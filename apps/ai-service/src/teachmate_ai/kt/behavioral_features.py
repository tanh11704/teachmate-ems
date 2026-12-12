"""Point-in-time BAKT features for a single attempt item."""

import re
from collections.abc import Iterable, Mapping
from dataclasses import dataclass
from datetime import datetime, timezone

from .errors import BehavioralFeatureSchemaError

FEATURE_VERSION = 1
FEATURE_NAMES = ("correct", "difficulty_index", "elapsed_seconds", "answer_changes", "skipped", "revisits")
INPUT_SCHEMA_VERSION = 1

_TIMESTAMP = re.compile(
    r"[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(?:\.[0-9]{1,6})?"
    r"(?:Z|[+-](?:[01][0-9]|2[0-3]):[0-5][0-9])"
)
_KINDS = {
    "question.opened",
    "answer.changed",
    "question.skipped",
    "question.revisited",
    "visit.ended",
    "item.correctness",
    "item.difficulty",
}


@dataclass(frozen=True)
class BehavioralFeatures:
    feature_version: int
    values: tuple[float, ...]
    mask: tuple[bool, ...]


@dataclass(frozen=True)
class _Observation:
    kind: str
    occurred_at: datetime
    available_at: datetime
    value: float | datetime | None


def _timestamp(value: object) -> datetime | None:
    if not isinstance(value, str) or not _TIMESTAMP.fullmatch(value):
        return None
    try:
        iso = value[:-1] + "+00:00" if value.endswith("Z") else value
        return datetime.fromisoformat(iso).astimezone(timezone.utc)
    except (ValueError, OverflowError):
        return None


def _observation_value(kind: str, value: object) -> float | datetime | None:
    match kind:
        case "item.correctness":
            if type(value) in (bool, int) and value in (0, 1):
                return float(value)
        case "item.difficulty":
            if type(value) in (int, float) and 0 <= value <= 1:
                return float(value)
        case "visit.ended":
            return _timestamp(value)
    return None


def _visible_observations(records: Iterable[object], cutoff: datetime) -> list[_Observation]:
    seen: dict[str, _Observation] = {}
    for record in records:
        if not isinstance(record, Mapping):
            raise BehavioralFeatureSchemaError("Bản ghi quan sát hành vi sai cấu trúc.")
        occurred_at = _timestamp(record.get("occurred_at"))
        available_at = _timestamp(record.get("available_at"))
        if occurred_at is None or available_at is None or not occurred_at <= available_at < cutoff:
            continue
        observation_id, kind = record.get("id"), record.get("kind")
        if (
            not isinstance(observation_id, str)
            or not observation_id.strip()
            or not isinstance(kind, str)
            or kind not in _KINDS
        ):
            raise BehavioralFeatureSchemaError("Bản ghi quan sát hành vi có mã hoặc loại không hợp lệ.")
        value = _observation_value(kind, record.get("value"))
        previous = seen.get(observation_id)
        if previous is not None:
            if (kind, occurred_at, value) != (previous.kind, previous.occurred_at, previous.value):
                raise BehavioralFeatureSchemaError("Bản ghi quan sát hành vi trùng mã và khác nội dung.")
            if previous.available_at <= available_at:
                continue
        seen[observation_id] = _Observation(kind, occurred_at, available_at, value)

    return sorted(seen.values(), key=lambda observation: (observation.occurred_at, observation.available_at))


def _latest_value(observations: list[_Observation], kind: str) -> float | None:
    latest = None
    for observation in observations:
        if observation.kind != kind:
            continue
        if (
            latest is not None
            and (latest.occurred_at, latest.available_at)
            == (observation.occurred_at, observation.available_at)
            and latest.value != observation.value
        ):
            raise BehavioralFeatureSchemaError("Có nhiều giá trị khác nhau tại cùng mốc quan sát hành vi.")
        latest = observation
    return latest.value if latest is not None and isinstance(latest.value, float) else None


def _elapsed_seconds(observations: list[_Observation], attempt_start: datetime | None) -> float | None:
    visits = [observation for observation in observations if observation.kind == "visit.ended"]
    if attempt_start is None or not visits:
        return None
    intervals = []
    for visit in visits:
        start = visit.value
        if not isinstance(start, datetime) or not attempt_start <= start <= visit.occurred_at:
            return None
        intervals.append((start, visit.occurred_at))
    elapsed = 0.0
    previous_end = attempt_start
    for start, end in sorted(intervals):
        if start < previous_end:
            return None
        elapsed += (end - start).total_seconds()
        previous_end = end
    return elapsed


def _check_feature_version(version: int) -> None:
    if type(version) is not int or version != FEATURE_VERSION:
        raise BehavioralFeatureSchemaError("Phiên bản feature BAKT chưa được hỗ trợ.")


def _transform(item: Mapping[str, object], as_of: str) -> BehavioralFeatures:
    cutoff = _timestamp(as_of)
    if cutoff is None:
        raise BehavioralFeatureSchemaError("Mốc dự đoán BAKT phải là thời gian ISO 8601 có múi giờ.")
    if not isinstance(item, Mapping):
        raise BehavioralFeatureSchemaError("Dữ liệu câu hỏi trong lượt làm bài sai cấu trúc.")
    schema_version = item.get("schema_version")
    records = item.get("observations")
    if type(schema_version) is not int or schema_version != INPUT_SCHEMA_VERSION:
        raise BehavioralFeatureSchemaError("Phiên bản dữ liệu đầu vào BAKT chưa được hỗ trợ.")
    if not isinstance(records, (list, tuple)):
        raise BehavioralFeatureSchemaError("Dữ liệu BAKT thiếu danh sách quan sát hợp lệ.")

    attempt_start = _timestamp(item.get("attempt_started_at"))
    observations = [
        row
        for row in _visible_observations(records, cutoff)
        if row.kind == "item.difficulty" or attempt_start is None or attempt_start <= row.occurred_at
    ]
    opened_at = next((row.occurred_at for row in observations if row.kind == "question.opened"), None)
    activity = [row.kind for row in observations if opened_at is not None and opened_at <= row.occurred_at]
    values = (
        _latest_value(observations, "item.correctness"),
        _latest_value(observations, "item.difficulty"),
        _elapsed_seconds(observations, attempt_start),
        float(activity.count("answer.changed")) if opened_at is not None else None,
        float("question.skipped" in activity) if opened_at is not None else None,
        float(activity.count("question.revisited")) if opened_at is not None else None,
    )
    return BehavioralFeatures(
        FEATURE_VERSION,
        tuple(0.0 if value is None else value for value in values),
        tuple(value is not None for value in values),
    )


def build_training_features(
    examples: Iterable[tuple[Mapping[str, object], str]], *, feature_version: int
) -> tuple[BehavioralFeatures, ...]:
    """Replay one item per example at the prediction cutoff for that example."""
    _check_feature_version(feature_version)
    return tuple(_transform(item, as_of) for item, as_of in examples)


def build_prediction_features(
    item: Mapping[str, object], *, as_of: str, feature_version: int
) -> BehavioralFeatures:
    """Use the feature version recorded with the model and the real prediction cutoff."""
    _check_feature_version(feature_version)
    return _transform(item, as_of)
