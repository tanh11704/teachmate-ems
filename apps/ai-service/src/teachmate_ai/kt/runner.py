import platform
import sys
from dataclasses import asdict, dataclass
from pathlib import Path
from tempfile import TemporaryDirectory

import numpy as np
import torch
import yaml

from .config import ExperimentConfig, canonical_json
from .dataset import file_sha256, load_snapshot
from .errors import ConfigError, DirtyWorkingTreeError, ExperimentError, SplitLeakageError
from .metrics import evaluate
from .models.bakt import Bakt
from .models.base import KnowledgeTracingBaseline
from .models.bkt import Bkt
from .models.dkt import Dkt
from .models.sakt import Sakt
from .registry import RunRegistry
from .reproducibility import git_state
from .sequences import Vocabulary, build_sequences, target_mask
from .splits import PARTITIONS, load_split

MODEL_NAMES = ("bkt", "dkt", "sakt")
BAKT_NAMES = ("bakt", "bakt-nobeh")
PROJECT_DIR = Path(__file__).resolve().parents[3]


@dataclass(frozen=True)
class RunResult:
    model: str
    metrics: dict[str, float | int]
    run_id: str
    version: str


def _model(name: str, config: ExperimentConfig, vocabulary: Vocabulary) -> KnowledgeTracingBaseline:
    dimensions = (len(vocabulary.skills) + 1, len(vocabulary.items) + 1, config.evaluation.max_seq_len)
    match name:
        case "bkt":
            return Bkt(config.models.bkt)
        case "dkt":
            return Dkt(config.models.dkt, *dimensions)
        case "sakt":
            return Sakt(config.models.sakt, *dimensions)
        case "bakt" | "bakt-nobeh":
            if config.models.bakt is None:
                raise ConfigError("Cấu hình chưa có models.bakt.")
            return Bakt(config.models.bakt, dimensions[0], dimensions[2], use_behavior=name == "bakt")
        case _:
            raise ConfigError("Model yêu cầu phải là bkt, dkt, sakt, bakt hoặc bakt-nobeh.")


def run_baselines(
    config: ExperimentConfig, models: tuple[str, ...], registry: RunRegistry, allow_dirty: bool = False
) -> list[RunResult]:
    commit, dirty = git_state(PROJECT_DIR)
    if dirty and not allow_dirty:
        raise DirtyWorkingTreeError("Worktree có thay đổi. Cần commit để chạy thí nghiệm chính thức.")
    if dirty:
        print("Cảnh báo: worktree có thay đổi. Run sẽ được gắn reproducible=false.", file=sys.stderr)

    snapshot = load_snapshot(
        Path(config.dataset.path), Path(config.dataset.manifest_path), for_experiment=True
    )
    results = []
    reference_split_sha = None
    reference_keys = None
    shared_tags = {
        "git_commit": commit,
        "git_dirty": str(dirty).lower(),
        "reproducible": str(not dirty).lower(),
        "dataset_snapshot_id": snapshot.manifest.snapshotId,
        "dataset_sha256": snapshot.sha256,
        "dataset_source": snapshot.manifest.source,
        "skill_mapping": snapshot.manifest.skillMapping,
        "config_hash": config.config_hash(),
        "seed": str(config.seed),
        "python_version": platform.python_version(),
        "torch_version": str(torch.__version__),
        "uv_lock_sha256": file_sha256(PROJECT_DIR / "uv.lock"),
    }

    for name in models:
        # Each model receives a fresh test gate backed by the same immutable split.
        split = load_split(Path(config.split.path), snapshot, config.split)
        if reference_split_sha is not None and split.sha256 != reference_split_sha:
            raise SplitLeakageError("Tệp split đã thay đổi giữa các mô hình.")
        reference_split_sha = split.sha256
        vocabulary = Vocabulary.from_train(split.train)
        train = build_sequences(split.train, vocabulary)
        valid = build_sequences(split.valid, vocabulary)
        model = _model(name, config, vocabulary)
        tags = {
            **shared_tags,
            "split_id": split.manifest.splitId,
            "split_sha256": split.sha256,
            "model": name,
        }
        run_id = registry.start_run(name, tags)
        try:
            fit = model.fit(train.students, valid.students, config.seed)
            registry.log_metrics(run_id, "valid", fit.valid_metrics)
            test = build_sequences(
                split.sealed_test.open_for_final_evaluation(split.selection.freeze()), vocabulary
            )
            targets = target_mask(test.students)
            prediction = model.predict(test.students)
            if prediction.keys != targets.keys or (
                reference_keys is not None and prediction.keys != reference_keys
            ):
                raise SplitLeakageError("Danh sách target dự đoán không khớp target chung.")
            reference_keys = targets.keys
            test_metrics = evaluate(targets.labels, prediction.probabilities, "test")
            registry.log_params(
                run_id,
                {
                    **model.hyperparameters(),
                    "dataset_sha256": snapshot.sha256,
                    "dataset_version": snapshot.manifest.snapshotId,
                    "code_revision": commit,
                    "feature_version": "bakt-features-v1" if name in BAKT_NAMES else "kt-sequences-v1",
                    "split_sha256": split.sha256,
                    "config_hash": config.config_hash(),
                    "seed": config.seed,
                    "best_epoch": fit.best_epoch,
                    "split_seed": config.split.seed,
                    "dropped_students": split.manifest.droppedStudents,
                    "dataset_rows": snapshot.manifest.rowCount,
                    "valid_unknown_skills": valid.unknown_skills,
                    "valid_unknown_items": valid.unknown_items,
                    "test_unknown_skills": test.unknown_skills,
                    "test_unknown_items": test.unknown_items,
                    **{f"{key}_students": len(getattr(split.manifest, key)) for key in PARTITIONS},
                },
            )
            registry.log_metrics(run_id, "test", test_metrics)
            with TemporaryDirectory() as temporary:
                directory = Path(temporary)
                model_dir = directory / "model"
                model_dir.mkdir()
                model.save(model_dir)
                (model_dir / "vocabulary.json").write_bytes(canonical_json(asdict(vocabulary)))
                (directory / "dataset.manifest.json").write_bytes(
                    canonical_json(snapshot.manifest.model_dump())
                )
                if config.registry.tracking_uri.startswith("sqlite:///"):
                    (directory / "split.manifest.json").write_bytes(split.content)
                else:
                    summary = split.manifest.model_dump(exclude=set(PARTITIONS))
                    summary["studentCounts"] = {key: len(getattr(split.manifest, key)) for key in PARTITIONS}
                    (directory / "split.summary.json").write_bytes(canonical_json(summary))
                # test predictions per (student, position), for paired comparisons between models
                np.savez_compressed(
                    directory / "test_predictions.npz",
                    users=np.array(sorted(split.manifest.test)),
                    keys=np.array(prediction.keys, dtype=np.int64).reshape(-1, 2),
                    labels=targets.labels.astype(np.int8),
                    probabilities=prediction.probabilities.astype(np.float64),
                )
                (directory / "metrics.json").write_bytes(
                    canonical_json({"valid": fit.valid_metrics, "test": test_metrics})
                )
                (directory / "config.yaml").write_text(
                    yaml.safe_dump(config.model_dump(), allow_unicode=True), encoding="utf-8"
                )
                registry.log_artifacts(run_id, directory)
            version = registry.register_model(
                run_id, f"{config.registry.registered_model_prefix}-{name}", "model", tags
            )
        except ExperimentError as error:
            registry.end_run(run_id, "FAILED", error.code)
            raise
        except Exception:
            registry.end_run(run_id, "FAILED", "UNEXPECTED_ERROR")
            raise
        registry.end_run(run_id, "FINISHED")
        results.append(RunResult(name, test_metrics, run_id, version))
    return results
