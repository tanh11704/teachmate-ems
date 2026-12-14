import hashlib
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile

from mlflow import MlflowClient

from scripts.mlops.tracking import download_candidate, track_training


class TrackingTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.root = Path(cls.enterClassContext(TemporaryDirectory(ignore_cleanup_errors=True)))
        uri = f"sqlite:///{(cls.root / 'tracking.db').as_posix()}"
        cls.client = MlflowClient(tracking_uri=uri, registry_uri=uri)
        for family in ("bakt", "irt"):
            name = f"teachmate-{family}"
            cls.client.create_experiment(name, artifact_location=(cls.root / name).as_uri())
            cls.client.create_registered_model(name)
        cls.dataset = cls.root / "synthetic.csv"
        cls.dataset.write_bytes(b"correct\n1\n0\n")

    def track(self, family, train):
        return track_training(
            self.client,
            family=family,
            dataset=self.dataset,
            dataset_version="synthetic-v1",
            code_revision="a" * 40,
            feature_version="test-v1",
            params={"seed": 23},
            train=train,
        )

    @staticmethod
    def train(snapshot, outputs):
        if snapshot.read_bytes() != b"correct\n1\n0\n":
            raise AssertionError("The trainer received different dataset bytes.")
        (outputs / "checkpoint.json").write_text('{"synthetic":true}', encoding="utf-8")
        return {"offline_metric": 0.75}

    def test_logs_and_registers_each_family_and_downloads_exact_version(self):
        for family in ("bakt", "irt"):
            with self.subTest(family=family):
                first = self.track(family, self.train)
                second = self.track(family, self.train)
                self.assertEqual(int(second.version), int(first.version) + 1)
                self.assertNotEqual(second.run_id, first.run_id)
                run = self.client.get_run(first.run_id)
                self.assertEqual(run.info.status, "FINISHED")
                self.assertEqual(self.client.get_experiment(run.info.experiment_id).name, first.name)
                self.assertEqual(
                    run.data.params["dataset_sha256"],
                    hashlib.sha256(self.dataset.read_bytes()).hexdigest(),
                )
                self.assertEqual(run.data.params["dataset_version"], "synthetic-v1")
                self.assertEqual(run.data.params["code_revision"], "a" * 40)
                self.assertEqual(run.data.params["feature_version"], "test-v1")
                self.assertEqual(run.data.params["training.seed"], "23")
                self.assertEqual(run.data.metrics, {"offline_metric": 0.75})
                self.assertEqual(first.tags, {"lifecycle": "candidate"})
                self.assertEqual(first.aliases, [])

                output = self.root / f"{family}.zip"
                result = download_candidate(
                    self.client, family=family, version=first.version, destination=output
                )
                self.assertEqual(result, output)
                with ZipFile(result) as bundle:
                    self.assertEqual(set(bundle.namelist()), {"checkpoint.json", "metrics.json"})
                    self.assertEqual(bundle.read("checkpoint.json"), b'{"synthetic":true}')
                with self.assertRaises(FileExistsError):
                    download_candidate(self.client, family=family, version=second.version, destination=output)
                self.assertEqual(
                    hashlib.sha256(output.read_bytes()).hexdigest(),
                    run.data.params["artifact_sha256"],
                )

    def test_invalid_training_marks_runs_failed_without_registering_a_version(self):
        experiment = self.client.get_experiment_by_name("teachmate-bakt")
        versions = self.client.search_model_versions("name = 'teachmate-bakt'")

        def changed_snapshot(snapshot, outputs):
            metrics = self.train(snapshot, outputs)
            snapshot.write_bytes(b"modified")
            return metrics

        for trainer, message in (
            (changed_snapshot, "Snapshot"),
            (lambda *_: {"invalid": float("nan")}, "metric"),
            (lambda *_: {"valid": 0.75}, "Thiếu artifact"),
        ):
            with self.subTest(message=message):
                with self.assertRaisesRegex(ValueError, message):
                    self.track("bakt", trainer)
                latest = self.client.search_runs(
                    [experiment.experiment_id], max_results=1, order_by=["start_time DESC"]
                )[0]
                self.assertEqual(latest.info.status, "FAILED")
        self.assertEqual(self.client.search_model_versions("name = 'teachmate-bakt'"), versions)

    def test_download_rejects_unlinked_or_cross_family_versions(self):
        foreign = self.track("irt", self.train)
        for run_id in (None, foreign.run_id):
            candidate = self.client.create_model_version(
                "teachmate-bakt", source=foreign.source, run_id=run_id
            )
            destination = self.root / "untrusted.zip"
            with self.assertRaisesRegex(ValueError, "nguồn"):
                download_candidate(
                    self.client, family="bakt", version=candidate.version, destination=destination
                )
            self.assertFalse(destination.exists())

    def test_download_rejects_replaced_artifact(self):
        candidate = self.track("bakt", self.train)
        replacement = self.root / "training-bundle.zip"
        replacement.write_bytes(b"replaced contents")
        self.client.log_artifact(candidate.run_id, str(replacement), artifact_path="candidate")
        destination = self.root / "replaced.zip"
        with self.assertRaisesRegex(ValueError, "Checksum"):
            download_candidate(self.client, family="bakt", version=candidate.version, destination=destination)
        self.assertFalse(destination.exists())
