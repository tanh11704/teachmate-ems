import hashlib
import platform
import sys
from collections import Counter
from dataclasses import dataclass
from pathlib import Path
from tempfile import TemporaryDirectory

import numpy as np
import yaml

from ..kt.config import canonical_json
from ..kt.dataset import file_sha256
from ..kt.errors import DirtyWorkingTreeError, ExperimentError
from ..kt.registry import RunRegistry
from ..kt.reproducibility import git_state
from .config import IrtConfig
from .responses import load_responses
from .stages import Stage, calibrate

PROJECT_DIR = Path(__file__).resolve().parents[3]


@dataclass(frozen=True)
class RunResult:
    run_id: str
    version: str
    stage_counts: dict[Stage, int]


def run_calibration(config: IrtConfig, registry: RunRegistry, allow_dirty: bool = False) -> RunResult:
    commit, dirty = git_state(PROJECT_DIR)
    if dirty and not allow_dirty:
        raise DirtyWorkingTreeError("Worktree có thay đổi. Cần commit để chạy hiệu chỉnh chính thức.")
    if dirty:
        print("Cảnh báo: worktree có thay đổi. Run sẽ được gắn reproducible=false.", file=sys.stderr)

    policy = config.gates.policy_version
    responses = load_responses(
        Path(config.dataset.path),
        Path(config.dataset.manifest_path),
        required_source="synthetic" if policy.startswith("synthetic-") else None,
    )
    snapshot = responses.snapshot
    config_hash = config.config_hash()
    lock_hash = file_sha256(PROJECT_DIR / "uv.lock")
    tags = {
        "git_commit": commit,
        "git_dirty": str(dirty).lower(),
        "reproducible": str(not dirty).lower(),
        "dataset_snapshot_id": snapshot.manifest.snapshotId,
        "dataset_sha256": snapshot.sha256,
        "dataset_source": snapshot.manifest.source,
        "config_hash": config_hash,
        "gate_policy_version": policy,
        "seed": str(config.seed),
        "python_version": platform.python_version(),
        "numpy_version": np.__version__,
        "uv_lock_sha256": lock_hash,
    }
    calibration_id = hashlib.sha256(f"{commit}{snapshot.sha256}{config_hash}{lock_hash}".encode()).hexdigest()
    run_id = registry.start_run("staged", tags)
    try:
        report = calibrate(responses.data, config)
        counts = Counter(item.stage for item in report.items)
        stage_counts = {stage: counts[stage] for stage in Stage}
        registry.log_metrics(
            run_id, "stage", {stage.value.lower(): count for stage, count in stage_counts.items()}
        )
        for stage, diagnostics in report.models.items():
            metrics = {
                "converged": int(diagnostics["converged"]),
                "iterations": diagnostics["iterations"],
            }
            for key, field in (("log_likelihood", "logLikelihood"), ("bic", "bic")):
                if diagnostics[field] is not None:
                    metrics[key] = diagnostics[field]
            registry.log_metrics(run_id, stage.value.lower(), metrics)

        payload = {
            "schemaVersion": 1,
            "calibrationId": calibration_id,
            "gatePolicyVersion": policy,
            "datasetSource": snapshot.manifest.source,
            "droppedRepeats": responses.dropped_repeats,
            "stageCounts": stage_counts,
            "models": report.models,
            "items": [item.payload() for item in report.items],
        }
        with TemporaryDirectory() as temporary:
            directory = Path(temporary)
            model_dir = directory / "model"
            model_dir.mkdir()
            (model_dir / "calibration.json").write_bytes(canonical_json(payload))
            (directory / "dataset.manifest.json").write_bytes(canonical_json(snapshot.manifest.model_dump()))
            (directory / "config.yaml").write_text(
                yaml.safe_dump(config.model_dump(), allow_unicode=True), encoding="utf-8"
            )
            registry.log_artifacts(run_id, directory)
        version = registry.register_model(
            run_id, f"{config.registry.registered_model_prefix}-staged", "model", tags
        )
    except ExperimentError as error:
        registry.end_run(run_id, "FAILED", error.code)
        raise
    except Exception:
        registry.end_run(run_id, "FAILED", "UNEXPECTED_ERROR")
        raise
    registry.end_run(run_id, "FINISHED")
    return RunResult(run_id, version, stage_counts)
