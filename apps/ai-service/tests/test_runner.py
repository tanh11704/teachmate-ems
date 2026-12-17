import json
from pathlib import Path

import pytest

from teachmate_ai.kt import runner
from teachmate_ai.kt.errors import DatasetNotFoundError, DirtyWorkingTreeError, InsufficientDataError
from teachmate_ai.kt.models.bkt import Bkt
from teachmate_ai.kt.sequences import StudentSequence
from teachmate_ai.kt.splits import SealedTestSet
from teachmate_ai.kt.torch_training import TorchBaseline


def test_all_runs_use_same_targets_and_sealed_test(prepared_config, registry, clean_git, monkeypatch):
    opened = []
    fitted = []
    target_counts = []
    original_open = SealedTestSet.open_for_final_evaluation
    original_evaluate = runner.evaluate

    def observe_fit(original):
        def fit(self, train, valid, seed):
            assert all(isinstance(student, StudentSequence) for student in train + valid)
            report = original(self, train, valid, seed)
            fitted.append(self.name)
            return report

        return fit

    def observe_open(self, token):
        assert len(fitted) == len(opened) + 1
        frame = original_open(self, token)
        opened.append(frame.user_id.unique().tolist())
        return frame

    def observe_evaluate(labels, probabilities, partition):
        target_counts.append(len(labels))
        return original_evaluate(labels, probabilities, partition)

    monkeypatch.setattr(Bkt, "fit", observe_fit(Bkt.fit))
    monkeypatch.setattr(TorchBaseline, "fit", observe_fit(TorchBaseline.fit))
    monkeypatch.setattr(SealedTestSet, "open_for_final_evaluation", observe_open)
    monkeypatch.setattr(runner, "evaluate", observe_evaluate)
    first = runner.run_baselines(prepared_config, runner.MODEL_NAMES, registry)
    second = runner.run_baselines(prepared_config, runner.MODEL_NAMES, registry)
    assert fitted == list(runner.MODEL_NAMES) * 2
    assert opened == [opened[0]] * 6
    assert target_counts == [target_counts[0]] * 6
    assert [result.metrics for result in first] == [result.metrics for result in second]
    for run in registry.runs.values():
        assert run["status"] == "FINISHED"
        assert run["tags"].keys() >= {
            "git_commit",
            "dataset_sha256",
            "split_id",
            "split_sha256",
            "config_hash",
            "seed",
            "uv_lock_sha256",
        }
        assert run["tags"]["skill_mapping"] == "single"
        assert run["tags"]["git_dirty"] == "false" and run["tags"]["reproducible"] == "true"
        assert run["params"]["dataset_sha256"] == run["tags"]["dataset_sha256"]
        assert run["params"]["dataset_version"] == run["tags"]["dataset_snapshot_id"]
        assert run["params"]["code_revision"] == run["tags"]["git_commit"]
        assert run["params"]["feature_version"] == "kt-sequences-v1"
        assert run["metrics"].keys() >= {"test_auc", "test_nll", "test_brier"}
        artifacts = run["artifacts"]
        assert artifacts["split.manifest.json"] == Path(prepared_config.split.path).read_bytes()
        assert artifacts.keys() >= {
            "dataset.manifest.json",
            "model/vocabulary.json",
            "config.yaml",
            "metrics.json",
        }
        artifact_name = "bkt_params.json" if run["name"] == "bkt" else "model.pt"
        assert f"model/{artifact_name}" in artifacts
        assert all(
            b"synthetic-000" not in value
            for path, value in artifacts.items()
            if path != "split.manifest.json"
        )
    assert sorted(registry.versions) == ["kt-baseline-bkt", "kt-baseline-dkt", "kt-baseline-sakt"]
    assert all(len(versions) == 2 for versions in registry.versions.values())


def test_remote_tracking_artifact_omits_student_ids(prepared_config, registry, clean_git):
    config = prepared_config.model_copy(
        update={
            "registry": prepared_config.registry.model_copy(update={"tracking_uri": "https://mlflow.example"})
        }
    )
    result = runner.run_baselines(config, ("bkt",), registry)[0]
    artifacts = registry.runs[result.run_id]["artifacts"]
    assert "split.manifest.json" not in artifacts
    summary = json.loads(artifacts["split.summary.json"])
    assert summary["studentCounts"] == {"train": 28, "valid": 4, "test": 8}
    assert "train" not in summary


def test_dirty_git_does_not_start_run_without_flag(prepared_config, registry, monkeypatch, capsys):
    monkeypatch.setattr(runner, "git_state", lambda _: ("ab" * 20, True))
    with pytest.raises(DirtyWorkingTreeError):
        runner.run_baselines(prepared_config, ("bkt",), registry)
    assert not registry.runs
    result = runner.run_baselines(prepared_config, ("bkt",), registry, allow_dirty=True)[0]
    assert "Cảnh báo" in capsys.readouterr().err
    tags = registry.runs[result.run_id]["tags"]
    assert tags["git_dirty"] == "true" and tags["reproducible"] == "false"
    assert registry.versions["kt-baseline-bkt"][0]["tags"] == tags


def test_missing_split_does_not_create_one(config, registry, clean_git):
    with pytest.raises(DatasetNotFoundError):
        runner.run_baselines(config, ("bkt",), registry)
    assert not Path(config.split.path).exists()
    assert not registry.runs


def test_fit_failure_ends_run_without_opening_test(prepared_config, registry, clean_git, monkeypatch):
    def fail_fit(*args):
        raise InsufficientDataError("Tập valid chỉ có một loại nhãn.")

    def unexpected_open(*args):
        pytest.fail("Test bị mở trước khi fit thành công.")

    monkeypatch.setattr(Bkt, "fit", fail_fit)
    monkeypatch.setattr(SealedTestSet, "open_for_final_evaluation", unexpected_open)
    with pytest.raises(InsufficientDataError):
        runner.run_baselines(prepared_config, ("bkt",), registry)
    run = registry.runs["1"]
    assert run["status"] == "FAILED" and run["failure_code"] == "INSUFFICIENT_DATA"
    assert not run["metrics"] and not registry.versions
