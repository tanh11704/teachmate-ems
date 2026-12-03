import json
from dataclasses import replace
from pathlib import Path

import pandas as pd
import pytest

from teachmate_ai.kt.errors import (
    ConfigError,
    InsufficientDataError,
    SnapshotMismatchError,
    SplitLeakageError,
)
from teachmate_ai.kt.errors import TestSetAccessError as AccessError
from teachmate_ai.kt.splits import ModelSelection, create_split, load_split


def test_split_is_stable_disjoint_and_complete(config, synthetic_snapshot, tmp_path):
    cfg = config.split
    first = create_split(synthetic_snapshot, cfg)
    original = Path(cfg.path).read_bytes()
    assert create_split(synthetic_snapshot, cfg).splitId == first.splitId
    assert Path(cfg.path).read_bytes() == original
    different_path = tmp_path / "different.json"
    different = cfg.model_copy(update={"path": str(different_path), "seed": cfg.seed + 1})
    assert create_split(synthetic_snapshot, different).splitId != first.splitId
    with pytest.raises(ConfigError):
        create_split(synthetic_snapshot, different.model_copy(update={"path": cfg.path}))
    assert Path(cfg.path).read_bytes() == original
    assert [len(first.train), len(first.valid), len(first.test)] == [28, 4, 8]
    assert len(set(first.train + first.valid + first.test)) == 40
    assert set(first.train + first.valid + first.test) == set(synthetic_snapshot.frame.user_id)


def test_filters_short_students_without_writing_id(config, synthetic_snapshot):
    frame = synthetic_snapshot.frame
    short = frame.iloc[:4].assign(user_id="private-short-id")
    snapshot = replace(synthetic_snapshot, frame=pd.concat([frame, short]))
    manifest = create_split(snapshot, config.split)
    assert manifest.droppedStudents == 1
    assert b"private-short-id" not in Path(config.split.path).read_bytes()


def test_split_floor_uses_configured_decimal_fraction(config, synthetic_snapshot):
    template = synthetic_snapshot.frame.iloc[:5]
    frame = pd.concat([template.assign(user_id=f"synthetic-{student}") for student in range(90)])
    manifest = create_split(replace(synthetic_snapshot, frame=frame), config.split)
    assert [len(manifest.train), len(manifest.valid), len(manifest.test)] == [63, 9, 18]


def test_split_reports_empty_partition(config, synthetic_snapshot):
    frame = synthetic_snapshot.frame
    snapshot = replace(synthetic_snapshot, frame=frame[frame.user_id.isin(frame.user_id.unique()[:8])])
    with pytest.raises(InsufficientDataError, match="valid"):
        create_split(snapshot, config.split)


@pytest.mark.parametrize(
    ("changes", "exception"),
    [
        (lambda value: {"test": [value["train"][0]]}, SplitLeakageError),
        (lambda _: {"test": []}, InsufficientDataError),
        (lambda _: {"snapshotSha256": "0" * 64}, SnapshotMismatchError),
        (lambda _: {"splitId": "0" * 64}, SnapshotMismatchError),
    ],
)
def test_rejects_invalid_split(prepared_config, synthetic_snapshot, changes, exception):
    path = Path(prepared_config.split.path)
    manifest = json.loads(path.read_bytes())
    path.write_text(json.dumps({**manifest, **changes(manifest)}), encoding="utf-8")
    with pytest.raises(exception):
        load_split(path, synthetic_snapshot)


def test_split_matches_config(prepared_config, synthetic_snapshot):
    config = prepared_config.split
    with pytest.raises(ConfigError):
        load_split(Path(config.path), synthetic_snapshot, config.model_copy(update={"seed": config.seed + 1}))


def test_test_partition_requires_its_own_frozen_selection(prepared_config, synthetic_snapshot):
    split = load_split(Path(prepared_config.split.path), synthetic_snapshot)
    sealed = split.sealed_test
    assert not hasattr(sealed, "frame")
    for wrong_token in (None, object(), ModelSelection().freeze()):
        with pytest.raises(AccessError):
            sealed.open_for_final_evaluation(wrong_token)
    token = split.selection.freeze()
    assert set(sealed.open_for_final_evaluation(token).user_id) == set(split.manifest.test)
    with pytest.raises(AccessError):
        sealed.open_for_final_evaluation(token)
