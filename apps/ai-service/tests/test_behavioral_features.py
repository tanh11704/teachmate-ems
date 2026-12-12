from math import isfinite

import pytest

from teachmate_ai.kt.behavioral_features import (
    FEATURE_NAMES,
    BehavioralFeatures,
    build_prediction_features,
    build_training_features,
)
from teachmate_ai.kt.errors import BehavioralFeatureSchemaError

START = "2026-01-01T08:00:00Z"


def at(second):
    return f"2026-01-01T08:00:{second:02d}Z"


def observation(kind, time, value=None, *, available=None):
    return {
        "id": f"{kind}-{time}",
        "kind": kind,
        "occurred_at": at(time),
        "available_at": at(time if available is None else available),
        "value": value,
    }


def attempt_item(*observations):
    return {"schema_version": 1, "attempt_started_at": START, "observations": observations}


def predict(item, second=50, *, feature_version=1):
    return build_prediction_features(item, as_of=at(second), feature_version=feature_version)


def test_v1_feature_order_units_and_masks():
    changed = observation("answer.changed", 3)
    item = attempt_item(
        observation("item.difficulty", 0, 0.75),
        observation("question.opened", 1),
        changed,
        observation("answer.changed", 4),
        observation("question.skipped", 5),
        observation("visit.ended", 6, at(1)),
        observation("question.revisited", 9),
        observation("visit.ended", 12, "2026-01-01T15:00:09.500+07:00"),
        observation("item.correctness", 14, False),
        {**changed, "available_at": at(20)},
    )

    assert FEATURE_NAMES == (
        "correct",
        "difficulty_index",
        "elapsed_seconds",
        "answer_changes",
        "skipped",
        "revisits",
    )
    expected = BehavioralFeatures(1, (0.0, 0.75, 7.5, 2.0, 1.0, 1.0), (True,) * 6)
    assert predict(item) == expected
    assert predict(attempt_item(*reversed(item["observations"]))) == expected


def test_train_replays_the_same_features_as_prediction_without_future_data():
    difficulty = observation("item.difficulty", 0, 0.8)
    opened = observation("question.opened", 1)
    visit = observation("visit.ended", 4, at(1))
    late_change = observation("answer.changed", 3, available=12)
    target_result = observation("item.correctness", 6, True, available=8)
    regrade = observation("item.correctness", 13, False)
    difficulty_update = observation("item.difficulty", 1, 0.3, available=15)
    future_revisit = observation("question.revisited", 16)
    history = attempt_item(
        regrade, late_change, difficulty, target_result, future_revisit, difficulty_update, opened, visit
    )

    trained = build_training_features(
        [(history, at(4)), (history, at(8)), (history, at(17))], feature_version=1
    )
    assert trained == (
        predict(attempt_item(difficulty, opened), 4),
        predict(attempt_item(difficulty, opened, visit), 8),
        predict(history, 17),
    )
    assert trained[0].mask == (False, True, False, True, True, True)
    assert trained[1].values == (0.0, 0.8, 3.0, 0.0, 0.0, 0.0)
    assert trained[1].mask == (False, True, True, True, True, True)
    assert predict(history, 10).values[0] == 1.0
    assert trained[2].values == (0.0, 0.3, 3.0, 1.0, 0.0, 1.0)
    assert trained[2].mask == (True,) * 6


@pytest.mark.parametrize(
    "bad_timestamp",
    [None, float("nan"), "2026-01-01T08:00:01", "2026-02-30T08:00:01Z", "2026-01-01T08:00:01+00:60"],
)
def test_missing_or_invalid_timestamps_do_not_become_visible(bad_timestamp):
    item = attempt_item(
        {**observation("question.opened", 1), "available_at": bad_timestamp},
        {**observation("item.correctness", 3, 1), "occurred_at": bad_timestamp},
        observation("item.difficulty", 2, 0),
        observation("answer.changed", 3, available=2),
        observation("visit.ended", 4, at(5)),
    )
    assert predict(item) == BehavioralFeatures(1, (0.0,) * 6, (False, True, False, False, False, False))


@pytest.mark.parametrize("invalid", [None, True, "0.5", float("nan"), float("inf"), -1, 2, 10**1000])
def test_invalid_numeric_values_are_masked_and_finite(invalid):
    vector = predict(
        attempt_item(
            observation("item.difficulty", 0, 0.2),
            observation("item.difficulty", 2, invalid),
            observation("item.correctness", 3, "1"),
        )
    )
    assert vector.mask == (False,) * 6
    assert all(isfinite(value) and value == 0.0 for value in vector.values)


def test_missing_or_overlapping_visits_do_not_override_other_features():
    item = attempt_item(
        observation("question.opened", 1),
        observation("visit.ended", 5, at(2)),
        observation("visit.ended", 6, at(4)),
    )
    assert predict(item).mask == (False, False, False, True, True, True)
    good_visit = attempt_item(observation("visit.ended", 5, at(2)))
    assert predict({**good_visit, "attempt_started_at": None}).mask == (False,) * 6
    assert predict(attempt_item(observation("visit.ended", 5, at(5)))).mask[2]


@pytest.mark.parametrize(
    "item",
    [
        None,
        {},
        {"schema_version": True, "observations": []},
        {"schema_version": 2, "observations": []},
        {"schema_version": 1, "observations": "invalid"},
        attempt_item("invalid"),
        attempt_item(observation("question.invalid", 1)),
    ],
)
def test_invalid_schema_fails_safely_on_both_paths(item):
    with pytest.raises(BehavioralFeatureSchemaError):
        predict(item)
    with pytest.raises(BehavioralFeatureSchemaError):
        build_training_features([(item, at(30))], feature_version=1)


def test_unsupported_feature_versions_and_bad_cutoff_fail_safely():
    with pytest.raises(BehavioralFeatureSchemaError):
        predict(attempt_item(), feature_version=True)
    with pytest.raises(BehavioralFeatureSchemaError):
        build_training_features([], feature_version=2)
    with pytest.raises(BehavioralFeatureSchemaError):
        build_prediction_features(attempt_item(), as_of="2026-01-01T08:00:50", feature_version=1)


def test_conflicting_visible_retries_fail_without_using_future_retries():
    changed = observation("answer.changed", 2)
    retry = {**changed, "occurred_at": at(3), "available_at": at(9)}
    item = attempt_item(observation("question.opened", 1), changed, retry)
    assert predict(item, 9).values[3] == 1.0
    with pytest.raises(BehavioralFeatureSchemaError):
        predict(item, 10)
