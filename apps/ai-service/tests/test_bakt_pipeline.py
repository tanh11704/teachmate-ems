"""BAKT on synthetic TeachMate telemetry: generator, point-in-time preparation, model and runner."""

import io

import numpy as np
import pandas as pd
import pytest

from teachmate_ai.kt import runner
from teachmate_ai.kt.bakt_prepare import prepare_bakt_snapshot
from teachmate_ai.kt.behavioral_features import _KINDS
from teachmate_ai.kt.config import ExperimentConfig
from teachmate_ai.kt.dataset import BAKT_COLUMNS, load_snapshot, manifest_path_for
from teachmate_ai.kt.errors import DatasetSchemaError
from teachmate_ai.kt.models.bakt import Bakt
from teachmate_ai.kt.sequences import Vocabulary, build_sequences
from teachmate_ai.kt.splits import create_split
from teachmate_ai.kt.synthetic_bakt import SyntheticBaktParams, generate_synthetic_bakt

SMALL = {"attempts": (3, 4), "items_per_attempt": (8, 12)}


def _snapshot(tmp_path, students=40, signal=1.0, seed=5):
    raw = tmp_path / f"raw-{signal}-{seed}"
    generate_synthetic_bakt(
        raw, SyntheticBaktParams(students=students, seed=seed, behavior_signal=signal, **SMALL)
    )
    out = prepare_bakt_snapshot(
        raw / "events.parquet",
        raw / "items.parquet",
        tmp_path / f"snap-{signal}-{seed}.parquet",
        "synthetic",
        "CC0-1.0",
    )
    return raw, out


def test_generator_is_deterministic_and_uses_feature_kinds(tmp_path):
    a = tmp_path / "a"
    b = tmp_path / "b"
    generate_synthetic_bakt(a, SyntheticBaktParams(students=5, seed=1, **SMALL))
    generate_synthetic_bakt(b, SyntheticBaktParams(students=5, seed=1, **SMALL))
    events = pd.read_parquet(a / "events.parquet")
    assert events.equals(pd.read_parquet(b / "events.parquet"))
    assert set(events.kind) <= _KINDS
    assert (events.occurred_ms <= events.available_ms).all()


def test_prepared_rows_match_truth(tmp_path):
    raw, out = _snapshot(tmp_path, students=10)
    snapshot = load_snapshot(out, manifest_path_for(out), for_experiment=True)
    truth = pd.read_parquet(raw / "truth.parquet")
    frame = snapshot.frame
    assert len(frame) == len(truth)
    merged = frame.merge(
        truth, left_on=["user_id", "item_id", "timestamp"], right_on=["user_id", "item_id", "opened_ms"]
    )
    assert len(merged) == len(frame)
    assert (merged.correct_x == merged.correct_y).all()
    assert (frame[[c for c in BAKT_COLUMNS if c.endswith("_mask")]] == 1).all().all()
    assert (frame.elapsed_seconds > 0).all()


def test_observation_after_next_open_is_not_used(tmp_path):
    raw, out = _snapshot(tmp_path, students=3)
    events = pd.read_parquet(raw / "events.parquet")
    before = pd.read_parquet(out)
    first = events.iloc[0]
    late = before.sort_values("timestamp").timestamp.iloc[1] + 5_000  # after the 2nd item of user 0 opens
    extra = first.copy()
    extra["kind"], extra["obs_id"] = "answer.changed", "late-change"
    extra["occurred_ms"] = extra["available_ms"] = late
    extra["value"] = np.nan
    position = events.index[(events.attempt_id == first.attempt_id) & (events.item_id == first.item_id)].max()
    events = pd.concat([events.iloc[: position + 1], extra.to_frame().T, events.iloc[position + 1 :]])
    events = events.astype({"occurred_ms": "int64", "available_ms": "int64", "attempt_started_ms": "int64"})
    events.to_parquet(raw / "events-late.parquet", index=False)
    after = pd.read_parquet(
        prepare_bakt_snapshot(
            raw / "events-late.parquet",
            raw / "items.parquet",
            tmp_path / "late.parquet",
            "synthetic",
            "CC0-1.0",
        )
    )
    pd.testing.assert_frame_equal(before, after)


def test_null_dataset_has_no_behaviour_signal(tmp_path):
    _, signal = _snapshot(tmp_path, students=120, signal=1.0)
    _, null = _snapshot(tmp_path, students=120, signal=0.0)

    def corr(path):
        f = pd.read_parquet(path)
        return abs(np.corrcoef(np.log(f.elapsed_seconds), f.correct)[0, 1])

    assert corr(signal) > 0.1
    assert corr(null) < 0.05


def test_partial_bakt_columns_are_rejected(tmp_path):
    _, out = _snapshot(tmp_path, students=3)
    frame = pd.read_parquet(out).drop(columns=["revisits_mask"])
    with pytest.raises(DatasetSchemaError):
        from teachmate_ai.kt.dataset import read_frame

        path = tmp_path / "partial.parquet"
        frame.to_parquet(path, index=False)
        read_frame(path)


def _bakt_config(tmp_path, out):
    values = {
        "experiment_name": "bakt-test",
        "seed": 3,
        "dataset": {"path": str(out), "manifest_path": str(manifest_path_for(out))},
        "split": {
            "path": str(tmp_path / "split.json"),
            "seed": 3,
            "train_fraction": 0.6,
            "valid_fraction": 0.2,
            "test_fraction": 0.2,
            "min_interactions_per_student": 5,
        },
        "evaluation": {"max_seq_len": 32},
        "models": {
            "bkt": {"max_iterations": 3, "tolerance": 0.001},
            "dkt": {
                "hidden_size": 8,
                "dropout": 0.0,
                "lr": 0.01,
                "batch_size": 8,
                "max_epochs": 1,
                "patience": 1,
            },
            "sakt": {
                "embed_dim": 8,
                "num_heads": 2,
                "dropout": 0.0,
                "lr": 0.01,
                "batch_size": 8,
                "max_epochs": 1,
                "patience": 1,
            },
            "bakt": {
                "embed_dim": 8,
                "hidden_size": 8,
                "aux_weight": 0.2,
                "dropout": 0.0,
                "lr": 0.01,
                "batch_size": 8,
                "max_epochs": 2,
                "patience": 1,
            },
        },
        "registry": {
            "tracking_uri": f"sqlite:///{(tmp_path / 'm.db').as_posix()}",
            "registered_model_prefix": "bakt-test",
        },
    }
    return ExperimentConfig.model_validate(values)


def test_runner_trains_bakt_on_shared_targets(tmp_path, registry, clean_git):
    _, out = _snapshot(tmp_path, students=30)
    config = _bakt_config(tmp_path, out)
    create_split(load_snapshot(out, manifest_path_for(out), for_experiment=True), config.split)
    results = runner.run_baselines(config, ("dkt", "bakt", "bakt-nobeh"), registry)
    assert [r.model for r in results] == ["dkt", "bakt", "bakt-nobeh"]
    assert len({r.metrics["n"] for r in results}) == 1
    keys = []
    for run in registry.runs.values():
        assert run["status"] == "FINISHED"
        data = np.load(io.BytesIO(run["artifacts"]["test_predictions.npz"]))
        keys.append(data["keys"])
    assert all(np.array_equal(k, keys[0]) for k in keys)
    bakt_params = [run["params"] for run in registry.runs.values() if run["tags"]["model"] == "bakt"][0]
    assert bakt_params["feature_version"] == "bakt-features-v1" and bakt_params["use_behavior"] is True


def test_prediction_for_an_answer_ignores_its_own_behaviour(tmp_path):
    _, out = _snapshot(tmp_path, students=8)
    frame = load_snapshot(out, manifest_path_for(out), for_experiment=True).frame
    sequences = build_sequences(frame, Vocabulary.from_train(frame)).students
    config = _bakt_config(tmp_path, out).models.bakt
    model = Bakt(config, skill_count=31, max_seq_len=64, use_behavior=True)
    model.fit(sequences, sequences, seed=1)
    seq = sequences[0]
    base = model.predict([seq]).probabilities
    target = 5  # change what the student did on answer 5 (correctness and behaviour)
    behavior = seq.behavior.copy()
    behavior[target, 1:5] = [500.0, 5.0, 1.0, 5.0]
    changed = type(seq)(seq.skills, seq.items, seq.correct.copy(), behavior)
    changed.correct[target] = 1 - changed.correct[target]
    after = model.predict([changed]).probabilities
    # probabilities[i] predicts answer i + 1; answers up to and including `target` are unaffected
    np.testing.assert_allclose(after[:target], base[:target])
    assert not np.allclose(after[target:], base[target:])
