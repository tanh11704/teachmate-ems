import json
from pathlib import Path
from zipfile import ZipFile

import pandas as pd
import pytest
import yaml

from teachmate_ai.irt import cli, runner
from teachmate_ai.irt.config import IrtConfig, load_config
from teachmate_ai.irt.responses import load_responses
from teachmate_ai.irt.stages import CalibrationReport, ItemResult, Stage
from teachmate_ai.kt.dataset import COLUMNS, file_sha256, manifest_path_for, write_manifest

SMOKE_CONFIG = Path(__file__).resolve().parents[1] / "configs/irt/synthetic-smoke.yaml"
VERSION = "question_version"
ROWS = [
    ("private-student-1", "question-a", "skill", 3000, 1, 1),
    ("private-student-1", "question-a", "skill", 1000, 0, 1),
    ("private-student-1", "question-a", "skill", 1000, 1, 1),
    ("private-student-1", "question-a", "skill", 1000, 1, 2),
    ("private-student-2", "question-a", "skill", 2000, 1, 1),
]


@pytest.fixture
def irt_cli(monkeypatch, registry):
    monkeypatch.setattr(cli, "MlflowRunRegistry", lambda *args: registry)
    monkeypatch.setattr(runner, "git_state", lambda _: ("ab" * 20, False))


def write_data(path, rows=ROWS, columns=(*COLUMNS, VERSION), source="synthetic"):
    frame = pd.DataFrame(rows, columns=columns)
    if path.suffix == ".parquet":
        frame.index = pd.Index(range(100, 100 + len(frame)))
        frame.to_parquet(path)
    else:
        frame.to_csv(path, index=False)
    write_manifest(path, source, "CC0-1.0", "single", allow_repeats=True)
    return path


def config_for(path):
    values = load_config(SMOKE_CONFIG).model_dump()
    values["dataset"] = {"path": str(path), "manifest_path": str(manifest_path_for(path))}
    return values


def run_cli(directory, config, *args):
    config_path = directory / "config.yaml"
    config_path.write_text(yaml.safe_dump(config), encoding="utf-8")
    return cli.main(["run", "--config", str(config_path), *args])


@pytest.mark.parametrize("suffix", [".csv", ".parquet"])
def test_dedup_and_reproducible_registry(suffix, tmp_path, registry, irt_cli):
    path = write_data(tmp_path / f"interactions{suffix}")
    original_sha = file_sha256(path)
    config = config_for(path)
    config["gates"]["simple_stats"]["min_responses"] = 1
    assert run_cli(tmp_path, config) == run_cli(tmp_path, config) == 0
    first, second = registry.runs.values()
    artifact = first["artifacts"]["model/calibration.json"]
    assert artifact == second["artifacts"]["model/calibration.json"]
    assert file_sha256(path) == original_sha

    payload = json.loads(artifact)
    assert payload["schemaVersion"] == 1 and len(payload["calibrationId"]) == 64
    assert payload["gatePolicyVersion"] == "synthetic-smoke-v1"
    assert payload["datasetSource"] == "synthetic"
    assert payload["evidenceKind"] == "SYNTHETIC_SMOKE"
    assert payload["droppedRepeats"] == 2
    assert [
        (item["questionVersion"], item["sampleSize"], item["correctCount"], item["incorrectCount"])
        for item in payload["items"]
    ] == [
        (1, 2, 1, 1),
        (2, 1, 1, 0),
    ]
    assert first["status"] == second["status"] == "FINISHED"
    assert first["metrics"]["stage_simple_stats"] == 2
    assert first["metrics"]["quality_gate_passed"] == 0
    assert payload["qualityGate"] == {
        "status": "FAILED",
        "reasons": ["NO_ITEMS_PASSED_IRT_GATE"],
        "eligibleItemCount": 0,
        "ineligibleItemCount": 2,
    }
    assert payload["publication"] == {
        "status": "BLOCKED",
        "reasons": ["D14_POLICY_NOT_APPROVED", "QUALITY_GATE_FAILED", "SYNTHETIC_DATA"],
    }
    assert set(first["tags"]) == {
        "git_commit",
        "git_dirty",
        "reproducible",
        "dataset_snapshot_id",
        "dataset_sha256",
        "dataset_source",
        "evidence_kind",
        "calibration_id",
        "publication_status",
        "config_hash",
        "gate_policy_version",
        "seed",
        "python_version",
        "numpy_version",
        "uv_lock_sha256",
    }
    assert first["tags"]["gate_policy_version"] == payload["gatePolicyVersion"]
    assert first["tags"]["dataset_source"] == payload["datasetSource"]
    assert first["tags"]["calibration_id"] == payload["calibrationId"]
    assert first["tags"]["evidence_kind"] == payload["evidenceKind"]
    assert first["tags"]["publication_status"] == payload["publication"]["status"]
    assert first["tags"]["reproducible"] == "true"
    assert set(first["artifacts"]) == {"config.yaml", "dataset.manifest.json", "model/calibration.json"}
    assert all(b"private-student" not in body for body in first["artifacts"].values())
    assert not registry.versions


@pytest.mark.parametrize("has_failed_item", [False, True])
def test_synthetic_cannot_publish_even_after_item_gate_passes(
    has_failed_item, tmp_path, monkeypatch, registry, irt_cli, capsys
):
    path = write_data(tmp_path / "interactions.csv")
    values = config_for(path)
    values["gates"]["policy_version"] = "benchmark-test-v1"
    items = [ItemResult("question-a", 1, 2, 1, 0.0, stage=Stage.ONE_PL)]
    items[0].record_gate(Stage.ONE_PL, [])
    if has_failed_item:
        items.append(ItemResult("question-a", 2, 1, 1, 0.0))
        items[1].record_gate(Stage.SIMPLE_STATS, ["LOW_SAMPLE"])
    monkeypatch.setattr(runner, "calibrate", lambda *_: CalibrationReport(items, {}))
    existing = {"irt-staged": [{"run_id": "previous-version"}], "irt-production": [{"run_id": "live"}]}
    registry.versions = {name: versions.copy() for name, versions in existing.items()}

    assert run_cli(tmp_path, values) == 0
    payload = json.loads(registry.runs["1"]["artifacts"]["model/calibration.json"])
    assert payload["evidenceKind"] == "SYNTHETIC_SMOKE"
    status = "FAILED" if has_failed_item else "PASSED"
    assert payload["qualityGate"] == {
        "status": status,
        "reasons": ["ITEMS_FAILED_IRT_GATE" if has_failed_item else "ALL_ITEMS_PASSED_IRT_GATE"],
        "eligibleItemCount": 1,
        "ineligibleItemCount": int(has_failed_item),
    }
    reasons = ["D14_POLICY_NOT_APPROVED", "SYNTHETIC_DATA"]
    if has_failed_item:
        reasons.insert(1, "QUALITY_GATE_FAILED")
    assert payload["publication"] == {"status": "BLOCKED", "reasons": reasons}
    assert "Dữ liệu synthetic, chỉ dùng kiểm tra pipeline" in capsys.readouterr().out
    assert registry.versions == existing


@pytest.mark.integration
def test_cli_sqlite_audits_pass_and_fail_without_registering_models(tmp_path, monkeypatch, capsys):
    monkeypatch.chdir(tmp_path)
    tracking_uri = "sqlite:///mlflow.db"
    assert cli.main(["synthetic", "--out", "smoke", "--students", "400", "--seed", "7"]) == 0
    frame = pd.read_parquet("smoke/interactions.parquet")
    low_sample = frame["item_id"].isin(["item-small", "item-sparse"])
    for status, subset in [("PASSED", frame.loc[~low_sample]), ("FAILED", frame.loc[low_sample])]:
        snapshot = tmp_path / f"{status}.parquet"
        subset.to_parquet(snapshot, index=False)
        write_manifest(snapshot, "synthetic", "CC0-1.0", "single")
        values = config_for(snapshot)
        values["registry"]["tracking_uri"] = tracking_uri
        assert run_cli(tmp_path, values, "--allow-dirty") == 0

    from mlflow import MlflowClient

    client = MlflowClient(tracking_uri=tracking_uri, registry_uri=tracking_uri)
    experiment = client.get_experiment_by_name(values["experiment_name"])
    runs = client.search_runs([experiment.experiment_id])
    assert len(runs) == 2
    statuses = set()
    for run in runs:
        assert run.info.status == "FINISHED"
        assert {artifact.path for artifact in client.list_artifacts(run.info.run_id)} == {
            "config.yaml",
            "dataset.manifest.json",
            "model",
        }
        path = Path(client.download_artifacts(run.info.run_id, "model/calibration.json"))
        payload = json.loads(path.read_bytes())
        status = payload["qualityGate"]["status"]
        statuses.add(status)
        reasons = ["D14_POLICY_NOT_APPROVED", "SYNTHETIC_DATA"]
        if status == "FAILED":
            reasons.insert(1, "QUALITY_GATE_FAILED")
        assert payload["publication"] == {"status": "BLOCKED", "reasons": reasons}
        assert payload["evidenceKind"] == "SYNTHETIC_SMOKE"
        assert run.data.tags["evidence_kind"] == payload["evidenceKind"]
        assert run.data.tags["publication_status"] == payload["publication"]["status"]
        assert run.data.tags["calibration_id"] == payload["calibrationId"]
        assert run.data.tags["gate_policy_version"] == payload["gatePolicyVersion"] == "synthetic-smoke-v1"
    assert statuses == {"PASSED", "FAILED"}
    assert not client.search_registered_models()
    assert not client.search_model_versions()
    output = capsys.readouterr().out
    assert "Gate thống kê đạt" in output
    assert "Gate thống kê trượt" in output


@pytest.mark.integration
@pytest.mark.parametrize("dirty", [False, True])
def test_cli_registers_candidate_without_publishing_failed_gate(tmp_path, monkeypatch, capsys, dirty):
    monkeypatch.chdir(tmp_path)
    monkeypatch.setattr(runner, "git_state", lambda _: ("ab" * 20, dirty))
    snapshot = write_data(tmp_path / "interactions.csv")
    values = config_for(snapshot)
    tracking_uri = f"sqlite:///{(tmp_path / 'mlflow.db').as_posix()}"
    values["registry"]["tracking_uri"] = tracking_uri
    values["experiment_name"] = "teachmate-irt"
    values["register_candidate"] = True
    args = ("--allow-dirty",) if dirty else ()
    assert run_cli(tmp_path, values, *args) == 0

    from mlflow import MlflowClient

    client = MlflowClient(tracking_uri=tracking_uri, registry_uri=tracking_uri)
    (candidate,) = client.search_model_versions("name = 'teachmate-irt'")
    assert candidate.tags == {"lifecycle": "candidate"} and not candidate.aliases
    run = client.get_run(candidate.run_id)
    assert run.info.status == "FINISHED"
    assert run.data.metrics["quality_gate_passed"] == 0
    assert run.data.params["dataset_sha256"] == file_sha256(snapshot)
    assert run.data.params["feature_version"] == "irt-responses-v1"
    assert run.data.params["code_revision"] == "ab" * 20
    assert run.data.params["git_dirty"] == str(dirty).lower()
    assert run.data.params["seed"] == str(values["seed"])
    bundle_path = Path(client.download_artifacts(candidate.run_id, "candidate/training-bundle.zip"))
    assert run.data.params["artifact_sha256"] == file_sha256(bundle_path)
    assert candidate.source.endswith("/candidate")
    with ZipFile(bundle_path) as bundle:
        report = json.loads(bundle.read("model/calibration.json"))
        assert json.loads(bundle.read("metrics.json")) == run.data.metrics
        assert report["qualityGate"]["status"] == "FAILED"
        assert report["publication"]["status"] == "BLOCKED"
        assert "dataset.manifest.json" in bundle.namelist()
    assert f"Đã đăng ký ứng viên teachmate-irt/{candidate.version}" in capsys.readouterr().out


def test_dirty_git_and_unexpected_failure(tmp_path, monkeypatch, registry, irt_cli, capsys):
    path = write_data(tmp_path / "interactions.parquet")
    values = config_for(path)
    monkeypatch.setattr(runner, "git_state", lambda _: ("ab" * 20, True))
    assert run_cli(tmp_path, values) == 2
    assert "GIT_TREE_DIRTY" in capsys.readouterr().err and not registry.runs
    assert run_cli(tmp_path, values, "--allow-dirty") == 0
    assert registry.runs["1"]["tags"]["reproducible"] == "false"

    def fail(_data, _config):
        raise RuntimeError("fit failure")

    monkeypatch.setattr(runner, "calibrate", fail)
    with pytest.raises(RuntimeError, match="fit failure"):
        runner.run_calibration(IrtConfig.model_validate(values), registry, allow_dirty=True)
    assert registry.runs["2"]["status"] == "FAILED"
    assert registry.runs["2"]["failure_code"] == "UNEXPECTED_ERROR"


@pytest.mark.parametrize(
    "suffix, version",
    [
        (".csv", None),
        (".csv", ""),
        (".csv", 0),
        (".csv", 1.5),
        (".csv", True),
        (".parquet", 0),
        (".parquet", 1.5),
        (".parquet", True),
    ],
)
def test_invalid_question_version_exits_before_run(suffix, version, tmp_path, registry, irt_cli, capsys):
    columns = COLUMNS if version is None else (*COLUMNS, VERSION)
    row = ROWS[0][:5] if version is None else (*ROWS[0][:5], version)
    path = write_data(tmp_path / f"interactions{suffix}", [row], columns)
    assert run_cli(tmp_path, config_for(path)) == 2
    error = capsys.readouterr().err
    assert "DATASET_SCHEMA_INVALID" in error and VERSION in error
    assert not registry.runs


@pytest.mark.parametrize(
    "source, expected",
    [("ednet", "CONFIG_INVALID"), ("pilot", "PILOT_CONSENT_REQUIRED")],
)
def test_source_checks_run_before_version_load(source, expected, tmp_path, registry, irt_cli, capsys):
    path = write_data(tmp_path / "interactions.csv", [ROWS[0][:5]], COLUMNS, source=source)
    assert run_cli(tmp_path, config_for(path)) == 2
    assert expected in capsys.readouterr().err and not registry.runs


def test_explicit_version_one_with_independent_benchmark_policy(tmp_path, registry, irt_cli):
    path = write_data(tmp_path / "interactions.parquet", [ROWS[0]], source="ednet")
    values = config_for(path)
    values["gates"]["policy_version"] = "benchmark-test-v1"
    assert run_cli(tmp_path, values) == 0
    payload = json.loads(registry.runs["1"]["artifacts"]["model/calibration.json"])
    assert payload["datasetSource"] == "ednet"
    assert payload["evidenceKind"] == "RESEARCH_BENCHMARK"
    assert payload["publication"] == {
        "status": "BLOCKED",
        "reasons": ["D14_POLICY_NOT_APPROVED", "QUALITY_GATE_FAILED"],
    }
    assert not registry.versions
    assert payload["droppedRepeats"] == 0
    assert [item["questionVersion"] for item in payload["items"]] == [1]


def test_snapshot_hash_and_original_row_index_are_verified(tmp_path, registry, irt_cli, capsys):
    path = write_data(tmp_path / "interactions.csv")
    with path.open("ab") as stream:
        stream.write(b"\n")
    assert run_cli(tmp_path, config_for(path)) == 2
    assert "DATASET_SNAPSHOT_MISMATCH" in capsys.readouterr().err

    path = tmp_path / "interactions.parquet"
    frame = pd.DataFrame(ROWS, columns=(*COLUMNS, VERSION), index=[1, 1, 2, 3, 4])
    frame.to_parquet(path)
    write_manifest(path, "synthetic", "CC0-1.0", "single", allow_repeats=True)
    assert run_cli(tmp_path, config_for(path)) == 2
    assert "DATASET_SCHEMA_INVALID" in capsys.readouterr().err
    assert not registry.runs


def test_snapshot_shape_including_users_is_deduplicated(tmp_path):
    path = write_data(tmp_path / "interactions.csv")
    responses = load_responses(path, manifest_path_for(path))
    assert responses.data.user_count == 2
    assert responses.data.sample_sizes.tolist() == [2, 1]
    assert responses.data.correct_counts.tolist() == [1, 1]


SMOKE_GATES = load_config(SMOKE_CONFIG).gates.model_dump()
GATE_KEYS = [()] + [(key,) for key in SMOKE_GATES]
GATE_KEYS += [
    (group, field) for group in ("simple_stats", "one_pl", "two_pl") for field in SMOKE_GATES[group]
]


@pytest.mark.parametrize("keys", GATE_KEYS)
def test_every_gate_field_is_required(keys, tmp_path, registry, irt_cli, capsys):
    values = config_for(tmp_path / "missing.parquet")
    parent, *tail = ("gates", *keys)
    section = values
    for key in (parent, *tail)[:-1]:
        section = section[key]
    del section[(parent, *tail)[-1]]
    assert run_cli(tmp_path, values) == 2
    assert "CONFIG_INVALID" in capsys.readouterr().err and not registry.runs


@pytest.mark.parametrize(
    "group, field, value",
    [
        ("one_pl", "min_responses", 1),
        ("two_pl", "min_discrimination", 10),
        ("one_pl", "max_rmsd", float("inf")),
        ("one_pl", "min_correct", True),
    ],
)
def test_invalid_gate_values(group, field, value, tmp_path, registry, irt_cli, capsys):
    values = config_for(tmp_path / "missing.parquet")
    values["gates"][group][field] = value
    assert run_cli(tmp_path, values) == 2
    assert "CONFIG_INVALID" in capsys.readouterr().err and not registry.runs
