"""Record offline BAKT/IRT training runs and recover their versioned artifacts."""

import hashlib
import json
import math
import re
import shutil
from collections.abc import Callable, Mapping
from contextlib import contextmanager
from pathlib import Path
from tempfile import TemporaryDirectory

from mlflow import MlflowClient
from mlflow.entities import Run
from mlflow.entities.model_registry import ModelVersion
from mlflow.exceptions import MlflowException

MODEL_NAMES = {"bakt": "teachmate-bakt", "irt": "teachmate-irt"}
REVISION = re.compile(r"(?:[a-f0-9]{40}|[a-f0-9]{64})")
SHA256 = re.compile(r"[a-f0-9]{64}")
VERSION_ID = re.compile(r"[A-Za-z0-9][A-Za-z0-9._-]{0,127}")
ARTIFACT_DIR = "candidate"
ARTIFACT_FILE = "training-bundle.zip"


def _sha256(path: Path) -> str:
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def verify_bundle_checksum(archive: Path, digest: str) -> None:
    if _sha256(archive) != digest:
        raise ValueError("Checksum artifact không khớp với lần chạy nguồn.")


def _experiment_id(client: MlflowClient, name: str) -> str:
    experiment = client.get_experiment_by_name(name)
    if experiment is None:
        try:
            return client.create_experiment(name)
        except MlflowException as error:
            if error.error_code != "RESOURCE_ALREADY_EXISTS":
                raise
            experiment = client.get_experiment_by_name(name)
            if experiment is None:
                raise
    if experiment.lifecycle_stage != "active":
        raise ValueError("Thí nghiệm MLflow đã bị lưu trữ.")
    return experiment.experiment_id


def track_training(
    client: MlflowClient,
    *,
    family: str,
    dataset: Path,
    dataset_version: str,
    code_revision: str,
    feature_version: str,
    params: Mapping[str, str | int | float | bool],
    train: Callable[[Path, Path], Mapping[str, float]],
    git_dirty: bool | None = None,
) -> ModelVersion:
    """Train on a dataset copy, then register the resulting checkpoint bundle.

    The callable receives the local snapshot and an empty output directory.
    It writes model files and reproduction metadata there and returns evaluation metrics.
    Pass the state of the training checkout to record it as an immutable run parameter.
    """
    name = MODEL_NAMES.get(family)
    if name is None:
        raise ValueError("Họ mô hình phải là bakt hoặc irt.")
    if not REVISION.fullmatch(code_revision) or not all(
        VERSION_ID.fullmatch(value) for value in (dataset_version, feature_version)
    ):
        raise ValueError("Thiếu phiên bản dữ liệu, feature hoặc Git commit hợp lệ.")
    if not params:
        raise ValueError("Cần tham số huấn luyện để tái lập lần chạy.")
    if not dataset.is_file():
        raise ValueError("Cần một tệp snapshot dữ liệu để huấn luyện.")

    run_id = client.create_run(_experiment_id(client, name)).info.run_id
    try:
        with TemporaryDirectory() as directory:
            work = Path(directory)
            inputs = work / "inputs"
            inputs.mkdir()
            snapshot = inputs / dataset.name
            shutil.copyfile(dataset, snapshot)
            dataset_digest = _sha256(snapshot)
            client.log_param(run_id, "dataset_sha256", dataset_digest)
            client.log_param(run_id, "dataset_version", dataset_version)
            client.log_param(run_id, "code_revision", code_revision)
            client.log_param(run_id, "feature_version", feature_version)
            if git_dirty is not None:
                client.log_param(run_id, "git_dirty", str(git_dirty).lower())
            for key, value in params.items():
                client.log_param(run_id, f"training.{key}", value)

            outputs = work / "outputs"
            outputs.mkdir()
            metrics = dict(train(snapshot, outputs))
            if not metrics or not all(math.isfinite(value) for value in metrics.values()):
                raise ValueError("Cần ít nhất một metric đánh giá và mọi giá trị phải hữu hạn.")
            if _sha256(snapshot) != dataset_digest:
                raise ValueError("Snapshot dữ liệu đã bị thay đổi trong lúc huấn luyện.")

            output_paths = list(outputs.rglob("*"))
            if outputs.is_symlink() or any(path.is_symlink() for path in output_paths):
                raise ValueError("Artifact huấn luyện không được chứa liên kết tượng trưng.")
            if not any(path.is_file() for path in output_paths):
                raise ValueError("Thiếu artifact huấn luyện.")

            for key, value in metrics.items():
                client.log_metric(run_id, key, value)
            (outputs / "metrics.json").write_text(
                json.dumps(metrics, sort_keys=True, allow_nan=False), encoding="utf-8"
            )
            archive = Path(shutil.make_archive(work / "training-bundle", "zip", outputs))
            client.log_param(run_id, "artifact_sha256", _sha256(archive))
            client.log_artifact(run_id, str(archive), artifact_path=ARTIFACT_DIR)
    except (Exception, KeyboardInterrupt):
        client.set_terminated(run_id, status="FAILED")
        raise

    client.set_terminated(run_id, status="FINISHED")
    if not any(model.name == name for model in client.search_registered_models(f"name = '{name}'")):
        try:
            client.create_registered_model(name)
        except MlflowException as error:
            if error.error_code != "RESOURCE_ALREADY_EXISTS":
                raise
    return client.create_model_version(
        name,
        source=f"runs:/{run_id}/{ARTIFACT_DIR}",
        run_id=run_id,
        tags={"lifecycle": "candidate"},
    )


def download_candidate(client: MlflowClient, *, family: str, version: int | str, destination: Path) -> Path:
    """Download the verified bundle for an exact registry version without loading it."""
    name = MODEL_NAMES.get(family)
    version = str(version)
    if name is None or not re.fullmatch(r"[1-9][0-9]*", version):
        raise ValueError("Cần họ mô hình và số phiên bản registry hợp lệ.")
    candidate = client.get_model_version(name, version)
    run = source_run(client, candidate)
    return _download_bundle(client, run, destination)


def source_run(client: MlflowClient, candidate: ModelVersion, *, for_approval: bool = False) -> Run:
    """Validate the run and its provenance before using a registry version."""
    if candidate.status != "READY" or not candidate.run_id:
        raise ValueError("Phiên bản mô hình chưa sẵn sàng hoặc thiếu lần chạy nguồn.")
    try:
        run = client.get_run(candidate.run_id)
    except MlflowException as error:
        if error.error_code != "RESOURCE_DOES_NOT_EXIST":
            raise
        raise ValueError("Phiên bản mô hình thiếu lần chạy nguồn.") from error
    source_uris = {
        f"runs:/{candidate.run_id}/{ARTIFACT_DIR}",
        f"{run.info.artifact_uri.rstrip('/')}/{ARTIFACT_DIR}",
    }
    experiment = client.get_experiment(run.info.experiment_id)
    params = run.data.params
    digest = params.get("artifact_sha256", "")
    if (
        run.info.status != "FINISHED"
        or run.info.lifecycle_stage != "active"
        or experiment.name != candidate.name
        or candidate.source not in source_uris
        or not REVISION.fullmatch(params.get("code_revision", ""))
        or not VERSION_ID.fullmatch(params.get("dataset_version", ""))
        or not VERSION_ID.fullmatch(params.get("feature_version", ""))
        or not SHA256.fullmatch(params.get("dataset_sha256", ""))
        or not SHA256.fullmatch(digest)
    ):
        raise ValueError("Phiên bản mô hình thiếu nguồn gốc có thể kiểm tra.")
    if for_approval:
        git_dirty = params.get("git_dirty")
        if (
            (candidate.name == MODEL_NAMES["irt"] and git_dirty != "false")
            or git_dirty not in (None, "false")
            or run.data.tags.get("git_dirty", "false") != "false"
            or run.data.tags.get("reproducible", "true") != "true"
        ):
            raise ValueError("Run không chứng minh được worktree sạch tại thời điểm huấn luyện.")
    return run


def _download_bundle(client: MlflowClient, run: Run, destination: Path) -> Path:
    with verified_bundle(client, run) as archive:
        return _copy_bundle(archive, destination)


def _copy_bundle(archive: Path, destination: Path) -> Path:
    # Exclusive creation protects earlier downloads when callers use the same destination.
    output = destination.open("xb")
    try:
        with output, archive.open("rb") as source:
            shutil.copyfileobj(source, output)
    except (Exception, KeyboardInterrupt):
        destination.unlink()
        raise
    return destination


@contextmanager
def verified_bundle(client: MlflowClient, run: Run):
    """Read the artifact through the tracking server and verify it before use."""
    with TemporaryDirectory() as directory:
        try:
            archive = Path(
                client.download_artifacts(run.info.run_id, f"{ARTIFACT_DIR}/{ARTIFACT_FILE}", directory)
            )
        except MlflowException as error:
            raise ValueError("Không tải được artifact từ lần chạy nguồn.") from error
        verify_bundle_checksum(archive, run.data.params["artifact_sha256"])
        yield archive
