"""TeachMate guards layered on top of MLflow's built-in basic authentication."""

import os
import re
from pathlib import Path
from threading import Lock
from urllib.parse import urlsplit

from flask import Response, after_this_request, g, request
from mlflow.environment_variables import _MLFLOW_SGI_NAME
from mlflow.exceptions import MlflowException
from mlflow.server import ARTIFACTS_DESTINATION_ENV_VAR
from mlflow.server.auth import authenticate_request_basic_auth, store
from mlflow.server.handlers import _get_model_registry_store, _get_tracking_store
from mlflow.utils.file_utils import local_file_uri_to_path
from mlflow.utils.uri import validate_path_is_safe

from scripts.mlops.promotion import ALIAS, AUDIT_PREFIX, GUARD_HEADER, parse_audit
from scripts.mlops.promotion_policy import (
    POLICY_PATH,
    compare,
    load_policy,
    training_metrics,
)
from scripts.mlops.tracking import (
    ARTIFACT_DIR,
    ARTIFACT_FILE,
    MODEL_NAMES,
    source_run,
    verify_bundle_checksum,
)

_write_lock = Lock()
_PROTECTED_MODELS = tuple(MODEL_NAMES.values())
_RUN_ID = re.compile(r"[0-9a-f]{32}")
_FORBIDDEN_MODEL_MUTATIONS = {
    "model-versions/delete",
    "model-versions/transition-stage",
    "registered-models/delete",
    "registered-models/delete-tag",
}
_USER_PERMISSION_WRITES = {"users/permissions/grant", "users/permissions/revoke"}
_RUN_WRITES = {
    "runs/log-metric",
    "runs/log-batch",
    "runs/log-parameter",
    "runs/set-tag",
    "runs/delete-tag",
    "runs/update",
    "runs/log-inputs",
    "runs/log-model",
    "runs/outputs",
}
_REGISTRY_MUTATIONS = (
    {
        "experiments/delete",
        "experiments/update",
        "runs/create",
        "runs/delete",
        "model-versions/create",
        "model-versions/set-tag",
        "model-versions/delete-tag",
        "registered-models/alias",
        "registered-models/create",
        "registered-models/rename",
    }
    | _FORBIDDEN_MODEL_MUTATIONS
    | _USER_PERMISSION_WRITES
    | _RUN_WRITES
)


def _reject(status: int = 403) -> Response:
    return Response("Thao tác không được phép trong registry nghiên cứu.", status=status)


def _local_metrics(family, run) -> dict:
    # The research stack serves artifacts from a local volume.
    destination = os.getenv(ARTIFACTS_DESTINATION_ENV_VAR)
    try:
        uri = urlsplit(run.info.artifact_uri)
        if not destination or uri.scheme != "mlflow-artifacts" or uri.netloc or not uri.path:
            raise ValueError("Thiếu kho artifact của run nguồn.")
        root = Path(destination).resolve(strict=True)
        archive = (root / uri.path.lstrip("/") / ARTIFACT_DIR / ARTIFACT_FILE).resolve(strict=True)
        if not archive.is_relative_to(root) or not archive.is_file():
            raise ValueError("Thiếu bundle của run nguồn.")
        verify_bundle_checksum(archive, run.data.params["artifact_sha256"])
        return training_metrics(archive, family, run)
    except OSError as error:
        raise ValueError("Không đọc được bundle của run nguồn.") from error


def _matches_published_policy(candidate, record) -> bool:
    family = next(key for key, name in MODEL_NAMES.items() if name == candidate.name)
    path = Path(os.getenv("TEACHMATE_MLFLOW_POLICY_PATH", str(POLICY_PATH)))
    try:
        policy = load_policy(family, path)
        rules = policy.conditions(family)
        run = source_run(_get_tracking_store(), candidate, for_approval=True)
        evidence = _local_metrics(family, run)
    except ValueError:
        return False
    creator = run.info.user_id
    metrics = [compare(rule, evidence.get(rule["metric"])) for rule in rules]
    return (
        candidate.tags.get("lifecycle") == "candidate"
        and creator
        and creator != "unknown"
        and creator != record["reviewer"]
        and record.get("run_creator") == creator
        and record.get("model") == candidate.name
        and record.get("version") == str(candidate.version)
        and record.get("run_id") == run.info.run_id
        and record.get("policy_version") == policy.version
        and record.get("policy_sha256") == policy.sha256
        and record.get("gate_result") == "passed"
        and record.get("metrics") == metrics
        and all(metric["passed"] for metric in metrics)
    )


def _model_versions(filter_string):
    token = None
    while True:
        page = _get_model_registry_store().search_model_versions(filter_string, page_token=token)
        yield from page
        token = page.token
        if not token:
            break


def _is_version_source(run_id: str) -> bool:
    return any(version.name in _PROTECTED_MODELS for version in _model_versions(f"run_id = '{run_id}'"))


def _protected_sources():
    tracking = _get_tracking_store()
    for name in _PROTECTED_MODELS:
        for version in _model_versions(f"name = '{name}'"):
            if version.run_id:
                yield tracking.get_run(version.run_id).info


def _protected_artifact_uris():
    for name in _PROTECTED_MODELS:
        experiment = _get_tracking_store().get_experiment_by_name(name)
        if experiment is not None:
            yield experiment.artifact_location
    for run in _protected_sources():
        yield run.artifact_uri


def _artifact_root(base: Path, uri: str) -> Path | None:
    location = urlsplit(uri)
    if location.scheme == "mlflow-artifacts":
        return (base / validate_path_is_safe(location.path.lstrip("/"))).resolve()
    if location.scheme == "file":
        return Path(local_file_uri_to_path(uri)).resolve()
    return None


def _run_is_frozen(run) -> bool:
    return run.status != "RUNNING" or _is_version_source(run.run_id)


def _is_frozen_artifact(base: Path, target: Path) -> bool:
    # MLflow constructs each run root as <stored experiment URI>/<run ID>/artifacts.
    # Find possible IDs from the canonical path and confirm the root in the tracking store.
    parts = target.relative_to(base).parts
    tracking = _get_tracking_store()
    for run_id, folder in zip(parts, parts[1:]):
        if folder.lower() != "artifacts" or not _RUN_ID.fullmatch(run_id.lower()):
            continue
        try:
            run = tracking.get_run(run_id.lower()).info
        except MlflowException as error:
            if error.error_code != "RESOURCE_DOES_NOT_EXIST":
                raise
            continue
        root = _artifact_root(base, run.artifact_uri)
        if root is not None and target.is_relative_to(root) and _run_is_frozen(run):
            return True
    return False


def _guard_artifact_write(path: str) -> Response | None:
    prefix = "artifacts/"
    if request.args or not path.startswith(prefix) or not path[len(prefix) :]:
        return _reject(400)
    destination = os.getenv(ARTIFACTS_DESTINATION_ENV_VAR)
    if not destination:
        return None
    if request.method == "PUT" and _MLFLOW_SGI_NAME.get() == "uvicorn":
        # The native ASGI upload invokes auth in a synthetic Flask request.
        # That context cannot keep the lock through the actual upload.
        return _reject()
    _lock_write()
    base = Path(destination).resolve()
    target = (base / validate_path_is_safe(path[len(prefix) :])).resolve()
    if not target.is_relative_to(base):
        return _reject()
    if request.method == "PUT":
        return _reject() if _is_frozen_artifact(base, target) else None
    for uri in _protected_artifact_uris():
        root = _artifact_root(base, uri)
        if root is not None and (target.is_relative_to(root) or root.is_relative_to(target)):
            return _reject()
    return None


def _lock_write() -> None:
    # The Compose stack runs one worker. Keep competing writes serialized through
    # MLflow's response, including status transitions and version registration.
    _write_lock.acquire()

    @after_this_request
    def release_lock(response):
        _write_lock.release()
        return response


def _apply_guard(username: str) -> Response | None:
    path = request.path
    # Assistant-generated delegation tokens skip authorization_function in MLflow.
    # The offline registry uses Basic credentials for every supported writer.
    if "/mlflow/assistant/" in path:
        return _reject()
    if path.endswith("/mlflow/users/current") and request.method == "GET":

        @after_this_request
        def mark_protected(response):
            response.headers[GUARD_HEADER] = "1"
            return response

    artifact_path = path.partition("/mlflow-artifacts/")[2]
    if request.method in ("PUT", "DELETE") and (
        artifact_path == "artifacts" or artifact_path.startswith("artifacts/")
    ):
        return _guard_artifact_write(artifact_path)
    if request.method == "POST" and artifact_path.startswith("mpu/"):
        # The Compose artifact store is local and does not support multipart uploads.
        return _reject()
    if request.method not in ("POST", "PATCH", "DELETE"):
        return None
    api_path = path.partition("/mlflow/")[2]
    if request.method == "POST" and api_path == "upload-artifact":
        # This AJAX endpoint takes its run target from the query string.
        run_id = request.args.get("run_id") or request.args.get("run_uuid")
        if not run_id:
            return _reject(400)
        _lock_write()
        run = _get_tracking_store().get_run(run_id).info
        return _reject() if _run_is_frozen(run) else None
    legacy_permissions = api_path.startswith("registered-models/permissions/")
    if api_path not in _REGISTRY_MUTATIONS and not legacy_permissions:
        return None
    # The guarded SDK writes use JSON. Reject query parameters on these paths
    # so the guard and MLflow cannot authorize different targets.
    if request.args:
        return _reject(400)
    body = request.get_json(force=True, silent=True)
    if not isinstance(body, dict):
        return _reject(400)
    if api_path == "runs/create":
        # MLflow normally accepts user_id from the client. Make the authenticated
        # account authoritative for the four-eyes check, including SDK callers.
        body.pop("userId", None)
        body["user_id"] = username
        return None
    if api_path in _RUN_WRITES or api_path == "runs/delete":
        identifiers = [body[key] for key in ("run_id", "runId", "run_uuid", "runUuid") if key in body]
        if not identifiers or not all(
            isinstance(value, str) and value == identifiers[0] for value in identifiers
        ):
            return _reject(400)
        _lock_write()
        tracking = _get_tracking_store()
        run = tracking.get_run(identifiers[0])
        if api_path in _RUN_WRITES:
            return _reject() if _run_is_frozen(run.info) else None
        protected_experiment = tracking.get_experiment(run.info.experiment_id).name in _PROTECTED_MODELS
        return _reject() if protected_experiment or _is_version_source(run.info.run_id) else None
    if api_path.startswith("experiments/"):
        tracking = _get_tracking_store()
        experiment_id = body.get("experiment_id", body.get("experimentId"))
        if not isinstance(experiment_id, str):
            return _reject(400)
        experiment = tracking.get_experiment(experiment_id)
        names = (experiment.name, body.get("new_name"), body.get("newName"))
        if any(name in _PROTECTED_MODELS for name in names):
            return _reject()
        if api_path == "experiments/delete":
            _lock_write()
            if any(run.experiment_id == experiment_id for run in _protected_sources()):
                return _reject()
        return None
    if api_path in _USER_PERMISSION_WRITES:
        resource_type = body.get("resource_type", body.get("resourceType"))
        name = body.get("resource_id", body.get("resourceId"))
        if resource_type == "registered_model" and name in _PROTECTED_MODELS:
            return _reject() if not store.get_user(username).is_admin else None
        return None
    if api_path == "registered-models/rename":
        # Renaming a model would move its aliases and audit across the boundary.
        names = (body.get("name"), body.get("new_name"), body.get("newName"))
        return _reject() if any(name in _PROTECTED_MODELS for name in names) else None
    if body.get("name") not in _PROTECTED_MODELS:
        return None
    if api_path in _FORBIDDEN_MODEL_MUTATIONS:
        return _reject()
    if api_path == "registered-models/create" or legacy_permissions:
        return _reject() if not store.get_user(username).is_admin else None
    if api_path == "model-versions/create":
        if any(
            str(tag.get("key", "")).startswith(AUDIT_PREFIX)
            for tag in body.get("tags") or []
            if isinstance(tag, dict)
        ):
            return _reject()
        _lock_write()
    if api_path == "model-versions/delete-tag" and str(body.get("key")).startswith(AUDIT_PREFIX):
        return _reject()

    audit_write = api_path == "model-versions/set-tag" and str(body.get("key")).startswith(AUDIT_PREFIX)
    approval_alias = api_path == "registered-models/alias" and body.get("alias") == ALIAS
    if not (audit_write or approval_alias):
        return None
    allowed = {name.strip() for name in os.getenv("TEACHMATE_MLFLOW_APPROVERS", "").split(",")}
    if username not in allowed or not store.get_user(username).is_admin:
        return _reject()
    if audit_write:
        _lock_write()
        if not isinstance(body.get("version"), str):
            return _reject(400)
        candidate = _get_model_registry_store().get_model_version(body["name"], body["version"])
        if body["key"] in candidate.tags:
            return _reject(409)
        try:
            _, record = parse_audit(body["key"], body["value"], candidate)
        except (KeyError, TypeError, ValueError):
            return _reject(400)
        if record["reviewer"] != username:
            return _reject()
        if record["action"] == "approved" and not _matches_published_policy(candidate, record):
            return _reject()
    return None


def authenticate():
    """Keep MLflow's credential checks and add guards on research registry writes."""
    if hasattr(g, "teachmate_mlflow_auth"):
        return g.teachmate_mlflow_auth
    auth = authenticate_request_basic_auth()
    if not isinstance(auth, Response):
        auth = _apply_guard(auth.username) or auth
    g.teachmate_mlflow_auth = auth
    return auth
