from pathlib import Path

import pytest
import yaml

from teachmate_ai.kt.cli import main
from teachmate_ai.kt.errors import DirtyWorkingTreeError
from teachmate_ai.kt.reproducibility import git_state

APP = Path(__file__).resolve().parents[1]


def test_ednet_missing_returns_code_2(tmp_path, capsys, clean_git, monkeypatch):
    monkeypatch.chdir(tmp_path)
    config = APP / "configs/baselines/ednet.yaml"
    assert main(["train", "--config", str(config), "--model", "bkt"]) == 2
    assert "[DATASET_NOT_FOUND] Chưa có" in capsys.readouterr().err
    assert not (tmp_path / ".research").exists()


@pytest.mark.parametrize(
    "invalid",
    [
        lambda split: split.pop("test_fraction"),
        lambda split: split.update(test_fraction=0.3),
        lambda split: split.update(train_fraction=1, valid_fraction=0.0),
        lambda split: split.update(min_interactions_per_student=1),
        lambda split: split.update(min_interactions_per_student=5.0),
    ],
)
def test_invalid_split_config_returns_code_2(tmp_path, capsys, config, invalid):
    values = config.model_dump()
    invalid(values["split"])
    path = tmp_path / "invalid.yaml"
    path.write_text(yaml.safe_dump(values), encoding="utf-8")
    assert main(["split", "--config", str(path)]) == 2
    assert "[CONFIG_INVALID]" in capsys.readouterr().err


def test_git_without_head_fails_closed(tmp_path):
    with pytest.raises(DirtyWorkingTreeError, match="HEAD"):
        git_state(tmp_path)


@pytest.mark.integration
def test_cli_sqlite_run_artifacts_and_versions(tmp_path, capsys, config, clean_git, monkeypatch):
    monkeypatch.chdir(tmp_path)
    values = config.model_dump()
    values["dataset"] = {
        "path": "smoke/interactions.parquet",
        "manifest_path": "smoke/interactions.manifest.json",
    }
    path = tmp_path / "config.yaml"
    path.write_text(yaml.safe_dump(values), encoding="utf-8")
    assert main(["synthetic", "--out", "smoke", "--students", "40", "--seed", "7"]) == 0
    assert (
        main(
            ["snapshot", "--data", values["dataset"]["path"], "--source", "synthetic", "--license", "CC0-1.0"]
        )
        == 0
    )
    assert main(["split", "--config", str(path)]) == 0
    train = ["train", "--config", str(path), "--model", "bkt"]
    assert main(train) == 0
    assert main(train) == 0
    assert "AUC" in capsys.readouterr().out

    from mlflow import MlflowClient

    client = MlflowClient(
        tracking_uri=config.registry.tracking_uri, registry_uri=config.registry.tracking_uri
    )
    assert [model.name for model in client.search_registered_models()] == ["kt-baseline-bkt"]
    versions = client.search_model_versions("name = 'kt-baseline-bkt'")
    assert {str(version.version) for version in versions} == {"1", "2"}
    for version in versions:
        assert version.tags.keys() >= {"git_commit", "dataset_sha256", "split_id", "config_hash"}
        assert version.tags["reproducible"] == "true"
        assert version.tags["skill_mapping"] == "first_tag"
        run = client.get_run(version.run_id)
        assert run.info.status == "FINISHED"
        assert run.data.metrics.keys() >= {"test_auc", "test_nll", "test_brier"}
        assert {artifact.path for artifact in client.list_artifacts(version.run_id, "model")} == {
            "model/bkt_params.json",
            "model/vocabulary.json",
        }
