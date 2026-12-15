import argparse
import io
import sys
from pathlib import Path

from .bakt_prepare import prepare_bakt_snapshot
from .compare import compare_runs
from .config import load_config
from .dataset import load_snapshot, write_manifest
from .errors import ExperimentError
from .registry import MlflowRunRegistry
from .runner import BAKT_NAMES, MODEL_NAMES, run_baselines
from .splits import create_split
from .synthetic import generate_synthetic
from .synthetic_bakt import SyntheticBaktParams, generate_synthetic_bakt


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

    bakt_synthetic = commands.add_parser(
        "synthetic-bakt", help="Tạo telemetry giả theo định dạng TeachMate cho BAKT (chỉ kiểm tra pipeline)."
    )
    bakt_synthetic.add_argument("--out", type=Path, required=True)
    bakt_synthetic.add_argument("--students", type=int, default=5000)
    bakt_synthetic.add_argument("--seed", type=int, default=42)
    bakt_synthetic.add_argument("--behavior-signal", type=float, default=1.0)
    bakt_synthetic.add_argument("--attempts", type=int, nargs=2, default=(8, 20), metavar=("MIN", "MAX"))

    bakt_prepare = commands.add_parser(
        "bakt-prepare", help="Telemetry -> snapshot BAKT qua behavioral_features v1 (kèm manifest)."
    )
    bakt_prepare.add_argument("--events", type=Path, required=True)
    bakt_prepare.add_argument("--items", type=Path, required=True)
    bakt_prepare.add_argument("--out", type=Path, required=True)
    bakt_prepare.add_argument("--source", choices=("synthetic", "pilot"), required=True)
    bakt_prepare.add_argument("--license", required=True)

    split = commands.add_parser("split", help="Tạo split cố định theo học sinh.")
    split.add_argument("--config", type=Path, required=True)

    train = commands.add_parser("train", help="Huấn luyện và ghi kết quả vào registry.")
    train.add_argument("--config", type=Path, required=True)
    train.add_argument("--model", choices=(*MODEL_NAMES, *BAKT_NAMES, "all"), required=True)
    train.add_argument("--allow-dirty", action="store_true", help="Cho chạy thử khi worktree có thay đổi.")

    compare = commands.add_parser(
        "compare", help="So sánh các run mới nhất trên cùng target, CI bootstrap theo học sinh."
    )
    compare.add_argument("--config", type=Path, required=True)
    compare.add_argument("--models", nargs="+", required=True)
    compare.add_argument("--reference", required=True)
    compare.add_argument("--out", type=Path, required=True)
    compare.add_argument("--n-boot", type=int, default=1000)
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
            case "synthetic-bakt":
                params = SyntheticBaktParams(
                    students=args.students,
                    seed=args.seed,
                    behavior_signal=args.behavior_signal,
                    attempts=tuple(args.attempts),
                )
                generate_synthetic_bakt(args.out, params)
                print(
                    f"Đã tạo telemetry giả {args.out} (behavior_signal={args.behavior_signal}); chỉ kiểm tra pipeline."
                )
            case "bakt-prepare":
                out = prepare_bakt_snapshot(args.events, args.items, args.out, args.source, args.license)
                print(f"Snapshot BAKT {out}")
            case "compare":
                config = load_config(args.config)
                result = compare_runs(config, args.models, args.reference, args.out, args.n_boot)
                print((args.out / "compare.csv").read_text(encoding="utf-8"), end="")
                print(
                    f"n_targets={result['n_targets']} n_students={result['n_students']} reproducible={result['reproducible']}"
                )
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
                if args.model == "all":
                    models = MODEL_NAMES + (BAKT_NAMES if config.models.bakt is not None else ())
                else:
                    models = (args.model,)
                registry = MlflowRunRegistry(config.registry, config.experiment_name)
                results = run_baselines(config, models, registry, args.allow_dirty)
                print(f"seed={config.seed} config_hash={config.config_hash()}")
                print(f"{'Model':<10} {'AUC':>10} {'NLL':>10} {'Brier':>10} {'n':>7} {'Version':>7}  Run ID")
                for result in results:
                    metrics = result.metrics
                    print(
                        f"{result.model:<10} {metrics['auc']:10.6f} {metrics['nll']:10.6f} "
                        f"{metrics['brier']:10.6f} {metrics['n']:7d} {result.version:>7}  {result.run_id}"
                    )
    except ExperimentError as error:
        print(f"[{error.code}] {error}", file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main())
