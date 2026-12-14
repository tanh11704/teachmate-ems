import hashlib
import platform
import shutil
import sys
from collections import Counter
from dataclasses import dataclass
from pathlib import Path
from tempfile import TemporaryDirectory

import numpy as np
import yaml

from ..kt.config import canonical_json
from ..kt.dataset import Source, file_sha256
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
    dataset_source: Source
    quality_gate_passed: bool
    stage_counts: dict[Stage, int]
    model_version: str | None = None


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
    source = snapshot.manifest.source
    evidence_kind = "SYNTHETIC_SMOKE" if source == "synthetic" else "RESEARCH_BENCHMARK"
    config_hash = config.config_hash()
    lock_hash = file_sha256(PROJECT_DIR / "uv.lock")
    calibration_id = hashlib.sha256(f"{commit}{snapshot.sha256}{config_hash}{lock_hash}".encode()).hexdigest()
    tags = {
        "git_commit": commit,
        "git_dirty": str(dirty).lower(),
        "reproducible": str(not dirty).lower(),
        "dataset_snapshot_id": snapshot.manifest.snapshotId,
        "dataset_sha256": snapshot.sha256,
        "dataset_source": source,
        "evidence_kind": evidence_kind,
        "calibration_id": calibration_id,
        "publication_status": "BLOCKED",
        "config_hash": config_hash,
        "gate_policy_version": policy,
        "seed": str(config.seed),
        "python_version": platform.python_version(),
        "numpy_version": np.__version__,
        "uv_lock_sha256": lock_hash,
    }
    run_id = registry.start_run("staged", tags)
    try:
        report = calibrate(responses.data, config)
        counts = Counter(item.stage for item in report.items)
        stage_counts = {stage: counts[stage] for stage in Stage}
        eligible_count = sum(item.passes_irt_gate for item in report.items)
        ineligible_count = len(report.items) - eligible_count
        quality_gate_passed = eligible_count > 0 and ineligible_count == 0
        if quality_gate_passed:
            quality_reason = "ALL_ITEMS_PASSED_IRT_GATE"
        elif eligible_count == 0:
            quality_reason = "NO_ITEMS_PASSED_IRT_GATE"
        else:
            quality_reason = "ITEMS_FAILED_IRT_GATE"

        # Caller-supplied policies are for research. Production policy approval is pending D14.
        publication_reasons = ["D14_POLICY_NOT_APPROVED"]
        if not quality_gate_passed:
            publication_reasons.append("QUALITY_GATE_FAILED")
        if source == "synthetic":
            publication_reasons.append("SYNTHETIC_DATA")

        registry.log_params(
            run_id,
            {
                "dataset_sha256": snapshot.sha256,
                "dataset_version": snapshot.manifest.snapshotId,
                "code_revision": commit,
                "git_dirty": str(dirty).lower(),
                "feature_version": "irt-responses-v1",
                "seed": config.seed,
                "gate_policy_version": policy,
                "config_hash": config_hash,
                **{
                    f"{section}.{key}": value
                    for section in ("prior", "estimation")
                    for key, value in getattr(config, section).model_dump().items()
                },
            },
        )
        metric_groups = {
            "stage": {stage.value.lower(): count for stage, count in stage_counts.items()},
            "quality_gate": {
                "passed": int(quality_gate_passed),
                "eligible_items": eligible_count,
                "ineligible_items": ineligible_count,
            },
        }
        for stage, diagnostics in report.models.items():
            metrics = {
                "converged": int(diagnostics["converged"]),
                "iterations": diagnostics["iterations"],
            }
            for key, field in (("log_likelihood", "logLikelihood"), ("bic", "bic")):
                if diagnostics[field] is not None:
                    metrics[key] = diagnostics[field]
            metric_groups[stage.value.lower()] = metrics
        for prefix, metrics in metric_groups.items():
            registry.log_metrics(run_id, prefix, metrics)

        payload = {
            "schemaVersion": 1,
            "calibrationId": calibration_id,
            "gatePolicyVersion": policy,
            "datasetSource": source,
            "evidenceKind": evidence_kind,
            "droppedRepeats": responses.dropped_repeats,
            "stageCounts": stage_counts,
            "qualityGate": {
                "status": "PASSED" if quality_gate_passed else "FAILED",
                "reasons": [quality_reason],
                "eligibleItemCount": eligible_count,
                "ineligibleItemCount": ineligible_count,
            },
            "publication": {"status": "BLOCKED", "reasons": publication_reasons},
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
            if config.register_candidate:
                (directory / "metrics.json").write_bytes(
                    canonical_json(
                        {
                            f"{prefix}_{name}": value
                            for prefix, metrics in metric_groups.items()
                            for name, value in metrics.items()
                        }
                    )
                )
                with TemporaryDirectory() as packaged:
                    bundle_root = Path(packaged)
                    candidate = bundle_root / "candidate"
                    candidate.mkdir()
                    archive = Path(shutil.make_archive(str(candidate / "training-bundle"), "zip", directory))
                    registry.log_params(run_id, {"artifact_sha256": file_sha256(archive)})
                    registry.log_artifacts(run_id, bundle_root)
    except ExperimentError as error:
        registry.end_run(run_id, "FAILED", error.code)
        raise
    except Exception:
        registry.end_run(run_id, "FAILED", "UNEXPECTED_ERROR")
        raise
    registry.end_run(run_id, "FINISHED")
    version = None
    if config.register_candidate:
        version = registry.register_model(run_id, "teachmate-irt", "candidate", {"lifecycle": "candidate"})
    return RunResult(run_id, source, quality_gate_passed, stage_counts, version)
