import argparse
import io
import sys
from pathlib import Path

from .config import load_config
from .dataset import load_snapshot, write_manifest
from .errors import ExperimentError
from .registry import MlflowRunRegistry
from .runner import MODEL_NAMES, run_baselines
from .splits import create_split
from .synthetic import generate_synthetic


def _parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        prog="kt-baselines", description="Chạy baseline knowledge tracing trên CPU."
    )
    commands = parser.add_subparsers(dest="command", required=True)

    snapshot = commands.add_parser("snapshot", help="Tạo manifest cho tệp tương tác đã chuẩn bị.")
    snapshot.add_argument("--data", type=Path, required=True)
    snapshot.add_argument("--source", choices=("synthetic", "ednet", "pilot"), required=True)
    snapshot.add_argument("--license", required=True)
    snapshot.add_argument("--skill-mapping", choices=("first_tag", "single"), default="first_tag")

    synthetic = commands.add_parser("synthetic", help="Tạo snapshot synthetic cho kiểm thử pipeline.")
    synthetic.add_argument("--out", type=Path, required=True)
    synthetic.add_argument("--students", type=int, required=True)
    synthetic.add_argument("--seed", type=int, required=True)

    split = commands.add_parser("split", help="Tạo split cố định theo học sinh.")
    split.add_argument("--config", type=Path, required=True)

    train = commands.add_parser("train", help="Huấn luyện và ghi kết quả vào registry.")
    train.add_argument("--config", type=Path, required=True)
    train.add_argument("--model", choices=(*MODEL_NAMES, "all"), required=True)
    train.add_argument("--allow-dirty", action="store_true", help="Cho chạy thử khi worktree có thay đổi.")
    return parser


def main(argv: list[str] | None = None) -> int:
    if argv is None and sys.platform == "win32":
        for stream in (sys.stdout, sys.stderr):
            if isinstance(stream, io.TextIOWrapper) and not stream.isatty():
                stream.reconfigure(encoding="utf-8")
    args = _parser().parse_args(argv)
    try:
        match args.command:
            case "snapshot":
                manifest = write_manifest(args.data, args.source, args.license, args.skill_mapping)
                print(f"Snapshot {manifest.snapshotId} ({manifest.rowCount} dòng)")
            case "synthetic":
                generate_synthetic(args.out, args.students, args.seed)
                print("Đã tạo snapshot synthetic để kiểm tra pipeline.")
            case "split":
                config = load_config(args.config)
                snapshot = load_snapshot(
                    Path(config.dataset.path), Path(config.dataset.manifest_path), for_experiment=True
                )
                split = create_split(snapshot, config.split)
                print(
                    f"Split {split.splitId} (train={len(split.train)}, valid={len(split.valid)}, test={len(split.test)})"
                )
            case "train":
                config = load_config(args.config)
                models = MODEL_NAMES if args.model == "all" else (args.model,)
                registry = MlflowRunRegistry(config.registry, config.experiment_name)
                results = run_baselines(config, models, registry, args.allow_dirty)
                print(f"seed={config.seed} config_hash={config.config_hash()}")
                print(f"{'Model':<6} {'AUC':>10} {'NLL':>10} {'Brier':>10} {'n':>7} {'Version':>7}  Run ID")
                for result in results:
                    metrics = result.metrics
                    print(
                        f"{result.model:<6} {metrics['auc']:10.6f} {metrics['nll']:10.6f} "
                        f"{metrics['brier']:10.6f} {metrics['n']:7d} {result.version:>7}  {result.run_id}"
                    )
    except ExperimentError as error:
        print(f"[{error.code}] {error}", file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main())
