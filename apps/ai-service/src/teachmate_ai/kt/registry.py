import os
from functools import cached_property
from pathlib import Path
from time import time
from typing import TYPE_CHECKING, Protocol

from .config import RegistryConfig

if TYPE_CHECKING:
    from mlflow import MlflowClient


class RunRegistry(Protocol):
    def start_run(self, name: str, tags: dict[str, str]) -> str: ...

    def log_params(self, run_id: str, params: dict) -> None: ...

    def log_metrics(self, run_id: str, prefix: str, metrics: dict[str, float | int]) -> None: ...

    def log_artifacts(self, run_id: str, directory: Path) -> None: ...

    def register_model(self, run_id: str, name: str, artifact_subpath: str, tags: dict[str, str]) -> str: ...

    def end_run(self, run_id: str, status: str, failure_code: str | None = None) -> None: ...


class MlflowRunRegistry:
    def __init__(self, config: RegistryConfig, experiment_name: str) -> None:
        self.tracking_uri = config.tracking_uri
        self.experiment_name = experiment_name

    @cached_property
    def client(self) -> "MlflowClient":
        # Set this before MLflow initializes its telemetry client.
        os.environ["MLFLOW_DISABLE_TELEMETRY"] = "true"
        os.environ.setdefault("MLFLOW_DISABLE_AGENT_HINT", "1")
        from mlflow import MlflowClient

        if self.tracking_uri.startswith("sqlite:///"):
            Path(self.tracking_uri.removeprefix("sqlite:///")).parent.mkdir(parents=True, exist_ok=True)
        return MlflowClient(tracking_uri=self.tracking_uri, registry_uri=self.tracking_uri)

    def start_run(self, name: str, tags: dict[str, str]) -> str:
        client = self.client
        from mlflow.exceptions import MlflowException

        experiment = client.get_experiment_by_name(self.experiment_name)
        if experiment is None:
            artifact_location = None
            if self.tracking_uri.startswith("sqlite:///"):
                artifact_location = Path(".research/mlartifacts").resolve().as_uri()
            try:
                experiment_id = client.create_experiment(self.experiment_name, artifact_location)
            except MlflowException as error:
                if error.error_code != "RESOURCE_ALREADY_EXISTS":
                    raise
                experiment_id = client.get_experiment_by_name(self.experiment_name).experiment_id
        else:
            experiment_id = experiment.experiment_id
        return client.create_run(experiment_id, tags=tags, run_name=name).info.run_id

    def log_params(self, run_id: str, params: dict) -> None:
        from mlflow.entities import Param

        self.client.log_batch(run_id, params=[Param(name, str(value)) for name, value in params.items()])

    def log_metrics(self, run_id: str, prefix: str, metrics: dict[str, float | int]) -> None:
        from mlflow.entities import Metric

        timestamp = int(time() * 1000)
        self.client.log_batch(
            run_id,
            metrics=[Metric(f"{prefix}_{name}", value, timestamp, 0) for name, value in metrics.items()],
        )

    def log_artifacts(self, run_id: str, directory: Path) -> None:
        self.client.log_artifacts(run_id, str(directory))

    def register_model(self, run_id: str, name: str, artifact_subpath: str, tags: dict[str, str]) -> str:
        from mlflow.exceptions import MlflowException
        from mlflow.utils.uri import append_to_uri_path

        if not self.client.search_registered_models(f"name = '{name}'", max_results=1):
            try:
                self.client.create_registered_model(name)
            except MlflowException as error:
                if error.error_code != "RESOURCE_ALREADY_EXISTS":
                    raise
        artifact_uri = self.client.get_run(run_id).info.artifact_uri
        version = self.client.create_model_version(
            name, append_to_uri_path(artifact_uri, artifact_subpath), run_id, tags=tags
        )
        return str(version.version)

    def end_run(self, run_id: str, status: str, failure_code: str | None = None) -> None:
        if failure_code is not None:
            self.client.set_tag(run_id, "failure_code", failure_code)
        self.client.set_terminated(run_id, status=status)
