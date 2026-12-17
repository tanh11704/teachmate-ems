"""Integration checks using a disposable local MLflow server and credentials."""

import hashlib
import json
import os
import secrets
import socket
import subprocess
import sys
import sysconfig
import time
import unittest
from concurrent.futures import ThreadPoolExecutor
from contextlib import contextmanager
from datetime import UTC, datetime
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch
from urllib.error import URLError
from urllib.request import urlopen
from zipfile import ZipFile

from mlflow import MlflowClient
from mlflow.exceptions import MlflowException
from mlflow.server import (
    ARTIFACT_ROOT_ENV_VAR,
    ARTIFACTS_DESTINATION_ENV_VAR,
    BACKEND_STORE_URI_ENV_VAR,
    SERVE_ARTIFACTS_ENV_VAR,
    get_app_client,
)
from mlflow.utils.credentials import get_default_host_creds
from mlflow.utils.rest_utils import http_request

from scripts.mlops.promotion import (
    ALIAS,
    AUDIT_PREFIX,
    _audit,
    download_approved,
    promote,
    revoke,
)
from scripts.mlops.tracking import MODEL_NAMES, download_candidate, track_training

REPO = Path(__file__).resolve().parents[2]


@contextmanager
def server(root, *, password=None, policy=None):
    root.mkdir()
    with socket.socket() as listener:
        listener.bind(("127.0.0.1", 0))
        port = listener.getsockname()[1]
    uri = f"http://127.0.0.1:{port}"
    # The Windows venv launcher starts a child process. Launch Python directly
    # so terminating the fixture closes the server's files.
    executable = sys._base_executable if os.name == "nt" else sys.executable
    env = os.environ | {
        ARTIFACT_ROOT_ENV_VAR: "mlflow-artifacts:/",
        ARTIFACTS_DESTINATION_ENV_VAR: str(root / "artifacts"),
        BACKEND_STORE_URI_ENV_VAR: f"sqlite:///{(root / 'tracking.db').as_posix()}",
        SERVE_ARTIFACTS_ENV_VAR: "true",
        "MLFLOW_DISABLE_AGENT_HINT": "1",
        "MLFLOW_SERVER_ENABLE_JOB_EXECUTION": "false",
        "PYTHONPATH": os.pathsep.join((str(REPO), sysconfig.get_path("purelib"))),
    }
    app = "mlflow.server.fastapi_app:app"
    app_options = []
    if password is not None:
        config_path = root / "basic_auth.ini"
        config_path.write_text(
            (REPO / "infrastructure/mlflow/basic_auth.ini")
            .read_text()
            .replace(
                "sqlite:////mlflow/basic_auth.db",
                f"sqlite:///{(root / 'basic_auth.db').as_posix()}",
            ),
            encoding="utf-8",
        )
        env |= {
            "MLFLOW_AUTH_CONFIG_PATH": str(config_path),
            "MLFLOW_AUTH_ADMIN_USERNAME": "admin",
            "MLFLOW_AUTH_ADMIN_PASSWORD": password,
            "MLFLOW_FLASK_SERVER_SECRET_KEY": secrets.token_urlsafe(32),
            "TEACHMATE_MLFLOW_APPROVERS": "admin",
            "TEACHMATE_MLFLOW_POLICY_PATH": str(policy),
            "_MLFLOW_SGI_NAME": "gunicorn",
        }
        app = "mlflow.server.auth:create_app"
        app_options = ["--factory", "--interface", "wsgi"]
    log_path = root / "server.log"
    with log_path.open("wb") as log:
        process = subprocess.Popen(
            [
                executable,
                "-X",
                "utf8",
                "-m",
                "uvicorn",
                app,
                "--host",
                "127.0.0.1",
                "--port",
                str(port),
                *app_options,
            ],
            cwd=root,
            env=env,
            stdout=log,
            stderr=subprocess.STDOUT,
        )
        try:
            deadline = time.monotonic() + 40
            while True:
                try:
                    with urlopen(f"{uri}/health", timeout=1):
                        break
                except (URLError, TimeoutError):
                    if process.poll() is not None or time.monotonic() > deadline:
                        raise RuntimeError(
                            "MLflow did not start.\n" + log_path.read_text(encoding="utf-8", errors="replace")
                        ) from None
                    time.sleep(0.2)
            yield uri
        finally:
            process.terminate()
            process.wait(timeout=10)


class PromotionTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.root = Path(cls.enterClassContext(TemporaryDirectory()))
        cls.passwords = {
            name: secrets.token_urlsafe(24)
            for name in ("admin", "researcher", "unlisted-admin", "legacy-owner")
        }
        cls.dataset = cls.root / "synthetic.csv"
        cls.dataset.write_bytes(b"correct\n1\n0\n")
        cls.policy = cls.root / "approved-fixture.json"
        cls.policy.write_text(
            json.dumps(
                {
                    family: {
                        "policy_version": f"{family}-test",
                        "status": "approved",
                        "approved_by": {
                            "research": "fixture-research",
                            "po": "fixture-po",
                        },
                        "approved_at": "2026-01-01T00:00:00Z",
                        "decision_ref": "fixture-decision",
                        "conditions": [
                            {
                                "metric": "auc" if family == "bakt" else "stability",
                                "direction": ">=" if family == "bakt" else "<=",
                                "threshold": 0.5,
                            }
                        ],
                    }
                    for family in MODEL_NAMES
                }
            ),
            encoding="utf-8",
        )
        cls.uri = cls.enterClassContext(
            server(cls.root / "server", password=cls.passwords["admin"], policy=cls.policy)
        )
        cls.client = MlflowClient(tracking_uri=cls.uri, registry_uri=cls.uri)
        with cls.credentials("admin"):
            auth = get_app_client("basic-auth", tracking_uri=cls.uri)
            for user in ("researcher", "unlisted-admin", "legacy-owner"):
                auth.create_user(username=user, password=cls.passwords[user])
            auth.update_user_admin(username="unlisted-admin", is_admin=True)
            for name in MODEL_NAMES.values():
                experiment_id = cls.client.create_experiment(name)
                cls.client.create_registered_model(name)
                auth.grant_user_permission("researcher", "experiment", experiment_id, "EDIT")
                auth.grant_user_permission("researcher", "registered_model", name, "EDIT")
                auth.grant_user_permission("legacy-owner", "registered_model", name, "MANAGE")

    @classmethod
    def credentials(cls, user):
        return patch.dict(
            os.environ,
            {
                "MLFLOW_TRACKING_USERNAME": user,
                "MLFLOW_TRACKING_PASSWORD": cls.passwords[user],
                "MLFLOW_TRACKING_TOKEN": "",
                "MLFLOW_SUPPRESS_PRINTING_URL_TO_STDOUT": "true",
                "MLFLOW_HTTP_REQUEST_MAX_RETRIES": "0",
                "TEACHMATE_MLFLOW_APPROVERS": "admin,researcher",
            },
        )

    def track(
        self,
        *,
        family="bakt",
        user="researcher",
        metrics=None,
        irt_gate_passed=True,
        git_dirty=False,
    ):
        def train(snapshot, outputs):
            self.assertEqual(snapshot.read_bytes(), self.dataset.read_bytes())
            (outputs / "checkpoint.txt").write_text("synthetic checkpoint", encoding="utf-8")
            if family == "irt":
                (outputs / "model").mkdir()
                (outputs / "model/calibration.json").write_text(
                    json.dumps(
                        {
                            "gatePolicyVersion": "fixture-calibration-v1",
                            "qualityGate": {
                                "status": "PASSED" if irt_gate_passed else "FAILED",
                                "eligibleItemCount": int(irt_gate_passed),
                                "ineligibleItemCount": int(not irt_gate_passed),
                            },
                        }
                    ),
                    encoding="utf-8",
                )
            return (
                {
                    "auc": 0.75,
                    "stability": 0.25,
                    "quality_gate_passed": int(irt_gate_passed),
                }
                if metrics is None
                else metrics
            )

        with self.credentials(user):
            params = {"seed": 23}
            if family == "irt":
                params["gate_policy_version"] = "fixture-calibration-v1"
            return track_training(
                self.client,
                family=family,
                dataset=self.dataset,
                dataset_version="snapshot-v1",
                code_revision="a" * 40,
                feature_version="features-v1",
                params=params,
                train=train,
                git_dirty=git_dirty,
            )

    def audit(self, version):
        candidate = self.client.get_model_version(version.name, version.version)
        keys = sorted(key for key in candidate.tags if key.startswith(AUDIT_PREFIX))
        return keys, [json.loads(candidate.tags[key]) for key in keys]

    def test_pending_blocks_both_families_and_audits_refusals(self):
        for family in MODEL_NAMES:
            with self.subTest(family=family):
                candidate = self.track(family=family)
                with self.credentials("admin"):
                    with self.assertRaisesRegex(ValueError, "chưa được Research và PO duyệt"):
                        promote(self.uri, family, candidate.version)
                    _, records = self.audit(candidate)
                    self.assertEqual(records[0]["action"], "denied")
                    self.assertEqual(records[0]["gate_result"], "failed")
                    self.assertNotIn(ALIAS, self.client.get_registered_model(candidate.name).aliases)

    def test_irt_requires_tm93_result_even_when_registry_policy_passes(self):
        failed = self.track(family="irt", irt_gate_passed=False)
        mismatched = self.track(
            family="irt",
            irt_gate_passed=False,
            metrics={"stability": 0.25, "quality_gate_passed": 1},
        )
        with self.credentials("admin"):
            for candidate, reason in (
                (failed, "Thiếu kết quả đạt"),
                (mismatched, "Artifact"),
            ):
                with self.subTest(version=candidate.version):
                    with self.assertRaisesRegex(ValueError, reason):
                        promote(self.uri, "irt", candidate.version, policy_path=self.policy)
                    self.assertEqual(self.audit(candidate)[1][-1]["action"], "denied")
                    self.assertNotIn(ALIAS, self.client.get_registered_model(candidate.name).aliases)

            # Retry through the server's audit API with matching metrics, but a failed report.
            _, records = self.audit(mismatched)
            attempted = {
                **records[-1],
                "action": "approved",
                "gate_result": "passed",
                "reason": None,
            }
            with self.assertRaises(MlflowException):
                _audit(self.client, mismatched, attempted, datetime.now(UTC))
            self.assertEqual(self.audit(mismatched)[1], records)

    def test_irt_requires_immutable_clean_checkout_provenance(self):
        for dirty in (True, None):
            with self.subTest(git_dirty=dirty):
                candidate = self.track(family="irt", git_dirty=dirty)
                with self.credentials("researcher"):
                    for key, value in (("git_dirty", "false"), ("reproducible", "true")):
                        with self.assertRaises(MlflowException):
                            self.client.set_tag(candidate.run_id, key, value)
                    if dirty:
                        with self.assertRaises(MlflowException):
                            self.client.log_param(candidate.run_id, "git_dirty", "false")
                with self.credentials("admin"):
                    with self.assertRaisesRegex(ValueError, "worktree sạch"):
                        promote(self.uri, "irt", candidate.version, policy_path=self.policy)
                    _, decisions = self.audit(candidate)
                    self.assertEqual(decisions[0]["action"], "denied")
                    self.assertNotIn(ALIAS, self.client.get_registered_model(candidate.name).aliases)
                    attempted = {
                        **decisions[0],
                        "run_creator": "researcher",
                        "action": "approved",
                        "gate_result": "passed",
                        "reason": None,
                        "metrics": [
                            {
                                "metric": "stability",
                                "direction": "<=",
                                "threshold": 0.5,
                                "value": 0.25,
                                "passed": True,
                            }
                        ],
                    }
                    with self.assertRaises(MlflowException):
                        _audit(self.client, candidate, attempted, datetime.now(UTC))
                    self.assertEqual(self.audit(candidate)[1], decisions)

    def test_reserved_models_require_admin_provisioning(self):
        with server(
            self.root / "unprovisioned",
            password=self.passwords["admin"],
            policy=self.policy,
        ) as uri:
            client = MlflowClient(tracking_uri=uri, registry_uri=uri)
            with self.credentials("admin"):
                auth = get_app_client("basic-auth", tracking_uri=uri)
                auth.create_user("researcher", self.passwords["researcher"])
            with self.credentials("researcher"):
                for name in MODEL_NAMES.values():
                    with self.assertRaises(MlflowException):
                        client.create_registered_model(name)
                self.assertFalse(client.search_registered_models())
                self.assertEqual(
                    client.create_registered_model("fixture-baseline").name,
                    "fixture-baseline",
                )
            with self.credentials("admin"):
                for name in MODEL_NAMES.values():
                    self.assertEqual(client.create_registered_model(name).name, name)

    def test_role_boundary_and_manually_set_alias(self):
        candidate = self.track(family="irt")
        with self.credentials("researcher"):
            run = self.client.get_run(candidate.run_id)
            self.assertEqual(run.info.user_id, "researcher")
            with http_request(
                get_default_host_creds(self.uri),
                "/ajax-api/3.0/mlflow/assistant/config",
                "GET",
            ) as response:
                self.assertIn(response.status_code, (401, 403))
            with self.assertRaisesRegex(ValueError, "System Admin"):
                promote(self.uri, "irt", candidate.version, policy_path=self.policy)
            with self.assertRaises(MlflowException):
                self.client.set_registered_model_alias(candidate.name, ALIAS, candidate.version)
            with self.assertRaises(MlflowException):
                self.client.rename_registered_model(candidate.name, "test-renamed-irt")
            with self.assertRaises(MlflowException):
                self.client.set_model_version_tag(
                    candidate.name, candidate.version, AUDIT_PREFIX + "forged", "{}"
                )
            with self.assertRaises(MlflowException):
                self.client.create_model_version(
                    candidate.name,
                    candidate.source,
                    candidate.run_id,
                    tags={AUDIT_PREFIX + "forged": "{}"},
                )
        with self.credentials("unlisted-admin"):
            with self.assertRaisesRegex(ValueError, "danh sách"):
                promote(self.uri, "irt", candidate.version, policy_path=self.policy)
            with self.assertRaises(MlflowException):
                self.client.set_registered_model_alias(candidate.name, ALIAS, candidate.version)
        with self.credentials("admin"):
            self.client.set_registered_model_alias(candidate.name, ALIAS, candidate.version)
            with self.assertRaisesRegex(ValueError, "chứng nhận duyệt"):
                download_approved(self.uri, "irt", self.root / "manual.zip")
            self.client.delete_registered_model_alias(candidate.name, ALIAS)

    def test_four_eyes_and_missing_provenance_and_bad_metrics(self):
        self_review = self.track(user="admin")
        below = self.track(metrics={"auc": 0.49})
        absent = self.track(metrics={"other": 0.75})
        log_metric = self.client.log_metric

        def log_nonfinite_auc(run_id, key, value):
            log_metric(run_id, key, float("inf") if key == "auc" else value)

        with patch.object(self.client, "log_metric", side_effect=log_nonfinite_auc):
            infinite = self.track(metrics={"auc": 0.75})
        with self.credentials("researcher"):
            experiment = self.client.get_experiment_by_name(below.name)
            run = self.client.create_run(experiment.experiment_id, tags={"mlflow.user": "admin"})
            self.assertEqual(run.info.user_id, "researcher")
            self.client.log_metric(run.info.run_id, "auc", 0.75)
            self.client.set_terminated(run.info.run_id, status="FINISHED")
            incomplete = self.client.create_model_version(
                below.name,
                f"runs:/{run.info.run_id}/candidate",
                run.info.run_id,
                tags={"lifecycle": "candidate"},
            )
        with self.credentials("admin"):
            for candidate, message in (
                (self_review, "Người duyệt phải khác"),
                (below, "không đạt ngưỡng"),
                (absent, "không đạt ngưỡng"),
                (infinite, "không khớp"),
                (incomplete, "thiếu nguồn gốc"),
            ):
                with self.subTest(version=candidate.version):
                    with self.assertRaisesRegex(ValueError, message):
                        promote(self.uri, "bakt", candidate.version, policy_path=self.policy)
                    self.assertEqual(self.audit(candidate)[1][0]["action"], "denied")

    def test_terminal_runs_reject_all_metadata_writes(self):
        candidate = self.track(metrics={"auc": 0.49})
        with self.credentials("researcher"):
            failed = self.client.create_run(self.client.get_experiment_by_name(candidate.name).experiment_id)
            self.client.set_terminated(failed.info.run_id, status="FAILED")
            with self.assertRaises(MlflowException):
                self.client.set_terminated(failed.info.run_id, status="FINISHED")
            self.assertEqual(self.client.get_run(failed.info.run_id).info.status, "FAILED")
            bodies = {
                "log-metric": {"key": "auc", "value": 0.99, "timestamp": 100, "step": 10},
                "log-batch": {"metrics": [{"key": "auc", "value": 0.99, "timestamp": 100, "step": 10}]},
                "log-parameter": {"key": "fixture-extra", "value": "test"},
                "set-tag": {"key": "reproducible", "value": "true"},
                "delete-tag": {"key": "reproducible"},
                "update": {"status": "FAILED"},
                "log-inputs": {"datasets": []},
                "log-model": {"model_json": "{}"},
                "outputs": {"models": []},
            }
            creds = get_default_host_creds(self.uri)
            for operation, body in bodies.items():
                for prefix in ("api", "ajax-api"):
                    with (
                        self.subTest(operation=operation, prefix=prefix),
                        http_request(
                            creds,
                            f"/{prefix}/2.0/mlflow/runs/{operation}",
                            "POST",
                            json={"run_id": candidate.run_id, **body},
                            extra_headers={"X-Requested-With": "XMLHttpRequest"},
                        ) as response,
                    ):
                        self.assertEqual(response.status_code, 403)
            with http_request(
                creds,
                "/api/2.0/mlflow/runs/log-metric",
                "POST",
                params={"run_id": candidate.run_id},
                json=bodies["log-metric"],
            ) as response:
                self.assertEqual(response.status_code, 400)
            self.assertEqual(self.client.get_run(candidate.run_id).data.metrics, {"auc": 0.49})

    def test_run_with_protected_version_is_frozen_while_running(self):
        with self.credentials("researcher"):
            name = MODEL_NAMES["bakt"]
            experiment_id = self.client.create_experiment("fixture-linked-run")
            run = self.client.create_run(experiment_id)
            self.client.log_artifact(run.info.run_id, str(self.dataset), artifact_path="candidate")
            self.client.create_model_version(name, f"runs:/{run.info.run_id}/candidate", run.info.run_id)
            with self.assertRaises(MlflowException):
                self.client.log_metric(run.info.run_id, "auc", 0.99)
            with self.assertRaises(MlflowException):
                self.client.set_terminated(run.info.run_id, status="FINISHED")
            self.assertEqual(self.client.get_run(run.info.run_id).info.status, "RUNNING")
            with self.assertRaises(MlflowException):
                self.client.delete_experiment(experiment_id)
            path = run.info.artifact_uri.removeprefix("mlflow-artifacts:/")
            with http_request(
                get_default_host_creds(self.uri), f"/api/2.0/mlflow-artifacts/artifacts/{path}", "DELETE"
            ) as response:
                self.assertEqual(response.status_code, 403)
            with http_request(
                get_default_host_creds(self.uri),
                f"/api/2.0/mlflow-artifacts/artifacts/{path}/candidate/{self.dataset.name}",
                "PUT",
                data=b"replacement",
            ) as response:
                self.assertEqual(response.status_code, 403)
            self.assertTrue(self.client.list_artifacts(run.info.run_id, "candidate"))

    def test_finished_run_rejects_upload_without_model_version(self):
        with self.credentials("researcher"):
            experiment_id = self.client.get_experiment_by_name(MODEL_NAMES["bakt"]).experiment_id
            run = self.client.create_run(experiment_id).info
            self.client.log_artifact(run.run_id, str(self.dataset))
            self.client.set_terminated(run.run_id, status="FINISHED")
            root = run.artifact_uri.removeprefix("mlflow-artifacts:/")
            with http_request(
                get_default_host_creds(self.uri),
                f"/api/2.0/mlflow-artifacts/artifacts/{root}/{self.dataset.name}",
                "PUT",
                data=b"replacement",
            ) as response:
                self.assertEqual(response.status_code, 403)

    def test_approved_bundle_cannot_be_overwritten(self):
        approved = self.track()
        try:
            with self.credentials("admin"):
                self.assertTrue(promote(self.uri, "bakt", approved.version, policy_path=self.policy))
                original_audit = self.audit(approved)
                run = self.client.get_run(approved.run_id)
                digest = run.data.params["artifact_sha256"]
            root = run.info.artifact_uri.removeprefix("mlflow-artifacts:/")
            bundle = "candidate/training-bundle.zip"
            with self.credentials("researcher"):
                creds = get_default_host_creds(self.uri)
                headers = {"X-Requested-With": "XMLHttpRequest"}
                for prefix in ("api", "ajax-api"):
                    with http_request(
                        creds,
                        f"/{prefix}/2.0/mlflow-artifacts/artifacts/{root}/{bundle}",
                        "PUT",
                        data=b"replacement",
                        extra_headers=headers,
                    ) as response:
                        self.assertEqual(response.status_code, 403)
                with http_request(
                    creds,
                    "/ajax-api/2.0/mlflow/upload-artifact",
                    "POST",
                    params={"run_id": approved.run_id, "path": bundle},
                    data=b"replacement",
                    extra_headers=headers,
                ) as response:
                    self.assertEqual(response.status_code, 403)
                for operation in ("create", "complete"):
                    with http_request(
                        creds,
                        f"/api/2.0/mlflow-artifacts/mpu/{operation}/{root}/candidate",
                        "POST",
                        json={"path": "training-bundle.zip"},
                    ) as response:
                        self.assertEqual(response.status_code, 403)
                destination = download_approved(self.uri, "bakt", self.root / "original-bundle.zip")
                self.assertEqual(hashlib.sha256(destination.read_bytes()).hexdigest(), digest)
                self.assertEqual(self.audit(approved), original_audit)
        finally:
            with self.credentials("admin"):
                revoke(self.uri, "bakt", "fixture cleanup", policy_path=self.policy)

    def test_mismatched_evidence_preserves_approval_and_artifacts(self):
        approved = self.track()
        log_metric = self.client.log_metric

        def log_different_auc(run_id, key, value):
            log_metric(run_id, key, 0.99 if key == "auc" else value)

        with patch.object(self.client, "log_metric", side_effect=log_different_auc):
            inconsistent = self.track(metrics={"auc": 0.49})
        with self.credentials("admin"):
            self.assertTrue(promote(self.uri, "bakt", approved.version, policy_path=self.policy))
            try:
                old_audit = self.audit(approved)
                with self.assertRaisesRegex(ValueError, "Metric của run không khớp"):
                    promote(self.uri, "bakt", inconsistent.version, policy_path=self.policy)
                decisions = self.audit(inconsistent)
                self.assertEqual(decisions[1][-1]["action"], "denied")
                attempted = {
                    **decisions[1][-1],
                    "action": "approved",
                    "gate_result": "passed",
                    "reason": None,
                    "metrics": [
                        {"metric": "auc", "value": 0.99, "direction": ">=", "threshold": 0.5, "passed": True}
                    ],
                }
                with self.assertRaises(MlflowException):
                    _audit(self.client, inconsistent, attempted, datetime.now(UTC))
                self.assertEqual(self.audit(inconsistent), decisions)
                artifact_path = self.client.get_run(approved.run_id).info.artifact_uri.removeprefix(
                    "mlflow-artifacts:/"
                )
                for prefix in ("api", "ajax-api"):
                    with http_request(
                        get_default_host_creds(self.uri),
                        f"/{prefix}/2.0/mlflow-artifacts/artifacts/{artifact_path}/candidate/training-bundle.zip",
                        "DELETE",
                        extra_headers={"X-Requested-With": "XMLHttpRequest"},
                    ) as response:
                        self.assertEqual(response.status_code, 403)
                self.assertEqual(
                    self.client.get_model_version_by_alias(approved.name, ALIAS).version, approved.version
                )
                self.assertEqual(self.audit(approved), old_audit)
                self.assertTrue(download_approved(self.uri, "bakt", self.root / "retained.zip").is_file())
            finally:
                revoke(self.uri, "bakt", "fixture cleanup", policy_path=self.policy)

    def test_server_rejects_a_policy_that_is_not_the_published_file(self):
        candidate = self.track()
        unpublished = self.root / "unpublished.json"
        unpublished.write_bytes(self.policy.read_bytes() + b"\n")
        with self.credentials("admin"):
            with self.assertRaises(MlflowException):
                promote(self.uri, "bakt", candidate.version, policy_path=unpublished)
            self.assertFalse(self.audit(candidate)[0])
            self.assertNotIn(ALIAS, self.client.get_registered_model(candidate.name).aliases)

    def test_move_download_revoke_and_audit_is_append_only(self):
        first = self.track()
        second = self.track(metrics={"auc": 0.5})
        with self.credentials("admin"):
            self.assertTrue(promote(self.uri, "bakt", first.version, policy_path=self.policy))
            self.assertFalse(promote(self.uri, "bakt", first.version, policy_path=self.policy))
            self.client.set_registered_model_tag(first.name, "fixture", "retain")
            keys, records = self.audit(first)
            self.assertEqual(len(keys), 1)
            self.assertEqual(records[0]["reviewer"], "admin")
            self.assertEqual(records[0]["policy_version"], "bakt-test")
            self.assertEqual(
                records[0]["policy_sha256"],
                hashlib.sha256(self.policy.read_bytes()).hexdigest(),
            )
            self.assertEqual(
                records[0]["metrics"],
                [
                    {
                        "metric": "auc",
                        "direction": ">=",
                        "threshold": 0.5,
                        "value": 0.75,
                        "passed": True,
                    }
                ],
            )
            with self.assertRaises(MlflowException):
                self.client.set_model_version_tag(first.name, first.version, keys[0], json.dumps(records[0]))
            with self.assertRaises(MlflowException):
                self.client.delete_model_version_tag(first.name, first.version, keys[0])

            self.assertTrue(promote(self.uri, "bakt", second.version, policy_path=self.policy))
            live = self.client.get_model_version_by_alias(second.name, ALIAS)
            self.assertEqual(live.version, second.version)
            self.assertEqual(self.audit(first), (keys, records))
        with self.credentials("researcher"):
            prior = download_candidate(
                self.client,
                family="bakt",
                version=first.version,
                destination=self.root / "old.zip",
            )
            approved = download_approved(self.uri, "bakt", self.root / "approved.zip")
            with ZipFile(prior) as old, ZipFile(approved) as new:
                self.assertEqual(old.read("checkpoint.txt"), new.read("checkpoint.txt"))
            with self.assertRaises(MlflowException):
                self.client.delete_registered_model_alias(second.name, ALIAS)
            with http_request(
                get_default_host_creds(self.uri),
                "/api/2.0/mlflow/registered-models/alias",
                "DELETE",
                params={"name": second.name, "alias": ALIAS},
                json={},
            ) as response:
                self.assertEqual(response.status_code, 400)

        for user in ("legacy-owner", "admin"):
            with self.subTest(user=user), self.credentials(user):
                for candidate in (first, second):
                    with self.assertRaises(MlflowException):
                        self.client.delete_model_version(candidate.name, candidate.version)
                with self.assertRaises(MlflowException):
                    self.client.delete_registered_model(second.name)
                with self.assertRaises(MlflowException):
                    self.client.delete_registered_model_tag(second.name, "fixture")
                self.assertEqual(
                    self.client.get_registered_model(second.name).tags["fixture"],
                    "retain",
                )
                self.assertEqual(
                    self.client.get_model_version_by_alias(second.name, ALIAS).version,
                    second.version,
                )
                self.assertEqual(self.audit(first), (keys, records))

        with self.credentials("legacy-owner"):
            auth = get_app_client("basic-auth", tracking_uri=self.uri)
            with self.assertRaises(MlflowException):
                auth.grant_user_permission("researcher", "registered_model", second.name, "MANAGE")
            with self.assertRaises(MlflowException):
                auth.revoke_user_permission("researcher", "registered_model", second.name)

        with self.credentials("admin"):
            experiment_id = self.client.get_run(second.run_id).info.experiment_id
            for action in (
                lambda: self.client.delete_run(second.run_id),
                lambda: self.client.delete_experiment(experiment_id),
                lambda: self.client.rename_experiment(experiment_id, "renamed-fixture"),
            ):
                with self.assertRaises(MlflowException):
                    action()
            self.assertEqual(self.client.get_run(second.run_id).info.lifecycle_stage, "active")
            with self.assertRaisesRegex(ValueError, "lý do"):
                revoke(self.uri, "bakt", " ", policy_path=self.policy)
            self.assertTrue(revoke(self.uri, "bakt", "fixture revoke", policy_path=self.policy))
            self.assertFalse(revoke(self.uri, "bakt", "fixture revoke", policy_path=self.policy))
            self.assertEqual(self.audit(second)[1][-1]["reason"], "fixture revoke")
            with self.assertRaisesRegex(ValueError, "chưa có phiên bản"):
                download_approved(self.uri, "bakt", self.root / "revoked.zip")
            self.client.set_registered_model_alias(first.name, ALIAS, first.version)
            with self.assertRaisesRegex(ValueError, "chứng nhận duyệt"):
                download_approved(self.uri, "bakt", self.root / "restored-manually.zip")
            self.client.delete_registered_model_alias(first.name, ALIAS)

    def test_retry_completes_alias_write_without_duplicate_audit(self):
        candidate = self.track(family="irt")
        with self.credentials("admin"):
            with (
                patch.object(MlflowClient, "set_registered_model_alias", side_effect=OSError),
                self.assertRaises(OSError),
            ):
                promote(self.uri, "irt", candidate.version, policy_path=self.policy)
            self.assertEqual(len(self.audit(candidate)[0]), 1)
            with self.assertRaisesRegex(ValueError, "chưa có phiên bản"):
                download_approved(self.uri, "irt", self.root / "interrupted.zip")
            self.assertTrue(promote(self.uri, "irt", candidate.version, policy_path=self.policy))
            self.assertEqual(len(self.audit(candidate)[0]), 1)
            self.assertTrue(revoke(self.uri, "irt", "test cleanup", policy_path=self.policy))

    def test_concurrent_requests_to_approve_same_version_write_one_decision(self):
        candidate = self.track(family="irt")
        with self.credentials("admin"), ThreadPoolExecutor(max_workers=2) as workers:
            approvals = [
                workers.submit(promote, self.uri, "irt", candidate.version, policy_path=self.policy)
                for _ in range(2)
            ]
            self.assertEqual(sorted(result.result(timeout=30) for result in approvals), [False, True])
            self.assertEqual(len(self.audit(candidate)[0]), 1)
            self.assertTrue(revoke(self.uri, "irt", "test cleanup", policy_path=self.policy))

    def test_unauthenticated_server_is_rejected_even_with_env_credentials(self):
        with (
            server(self.root / "no-auth") as uri,
            self.credentials("admin"),
            self.assertRaisesRegex(ValueError, "Không xác thực"),
        ):
            promote(uri, "bakt", "1", policy_path=self.policy)

    def test_basic_auth_first_start_requires_a_nonempty_strong_password(self):
        for password, message in (
            ("", "MLFLOW_AUTH_ADMIN_PASSWORD"),
            ("short", "at least 12"),
        ):
            with (
                self.subTest(message=message),
                self.assertRaisesRegex(RuntimeError, message),
                server(self.root / message, password=password, policy=self.policy),
            ):
                self.fail("MLflow started without a valid bootstrap admin password")
