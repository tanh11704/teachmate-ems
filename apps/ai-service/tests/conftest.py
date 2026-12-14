from pathlib import Path

import pytest

from teachmate_ai.kt.config import ExperimentConfig, load_config
from teachmate_ai.kt.dataset import load_snapshot, manifest_path_for
from teachmate_ai.kt.splits import create_split
from teachmate_ai.kt.synthetic import generate_synthetic


class InMemoryRunRegistry:
    def __init__(self) -> None:
        self.runs = {}
        self.versions = {}

    def start_run(self, name, tags):
        run_id = str(len(self.runs) + 1)
        self.runs[run_id] = {"name": name, "tags": tags, "metrics": {}, "status": "RUNNING"}
        return run_id

    def log_params(self, run_id, params):
        self.runs[run_id].setdefault("params", {}).update(params)

    def log_metrics(self, run_id, prefix, metrics):
        self.runs[run_id]["metrics"].update({f"{prefix}_{key}": value for key, value in metrics.items()})

    def log_artifacts(self, run_id, directory):
        self.runs[run_id].setdefault("artifacts", {}).update(
            {
                path.relative_to(directory).as_posix(): path.read_bytes()
                for path in directory.rglob("*")
                if path.is_file()
            }
        )

    def register_model(self, run_id, name, artifact_subpath, tags):
        versions = self.versions.setdefault(name, [])
        versions.append({"run_id": run_id, "source": artifact_subpath, "tags": tags})
        return str(len(versions))

    def end_run(self, run_id, status, failure_code=None):
        self.runs[run_id].update(status=status, failure_code=failure_code)


@pytest.fixture
def registry():
    return InMemoryRunRegistry()


@pytest.fixture
def synthetic_path(tmp_path):
    return generate_synthetic(tmp_path / "synthetic", students=40, seed=7)


@pytest.fixture
def synthetic_snapshot(synthetic_path):
    return load_snapshot(synthetic_path, manifest_path_for(synthetic_path))


@pytest.fixture
def config(tmp_path, synthetic_path):
    template = Path(__file__).resolve().parents[1] / "configs/baselines/synthetic-smoke.yaml"
    values = load_config(template).model_dump()
    values["dataset"] = {"path": str(synthetic_path), "manifest_path": str(manifest_path_for(synthetic_path))}
    values["split"]["path"] = str(tmp_path / "split.json")
    values["registry"]["tracking_uri"] = f"sqlite:///{(tmp_path / 'mlflow.db').as_posix()}"
    return ExperimentConfig.model_validate(values)


@pytest.fixture
def prepared_config(config, synthetic_snapshot):
    create_split(synthetic_snapshot, config.split)
    return config


@pytest.fixture
def clean_git(monkeypatch):
    monkeypatch.setattr("teachmate_ai.kt.runner.git_state", lambda _: ("ab" * 20, False))


@pytest.fixture
def csv_snapshot(tmp_path):
    return tmp_path / "interactions.csv"
