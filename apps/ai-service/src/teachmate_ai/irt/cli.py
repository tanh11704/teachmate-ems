import argparse
import io
import sys
from pathlib import Path

from ..kt.errors import ExperimentError
from ..kt.registry import MlflowRunRegistry
from .config import load_config
from .runner import run_calibration
from .synthetic import generate_synthetic


def _parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(prog="irt-calibrate", description="Hiệu chỉnh IRT theo bậc trên CPU.")
    commands = parser.add_subparsers(dest="command", required=True)
    synthetic = commands.add_parser("synthetic", help="Tạo snapshot synthetic để kiểm thử pipeline.")
    synthetic.add_argument("--out", type=Path, required=True)
    synthetic.add_argument("--students", type=int, required=True)
    synthetic.add_argument("--seed", type=int, required=True)
    run = commands.add_parser("run", help="Hiệu chỉnh và lưu báo cáo kiểm tra vào MLflow.")
    run.add_argument("--config", type=Path, required=True)
    run.add_argument("--allow-dirty", action="store_true", help="Cho chạy thử khi worktree có thay đổi.")
    return parser


def main(argv: list[str] | None = None) -> int:
    if argv is None and sys.platform == "win32":
        for stream in (sys.stdout, sys.stderr):
            if isinstance(stream, io.TextIOWrapper) and not stream.isatty():
                stream.reconfigure(encoding="utf-8")
    args = _parser().parse_args(argv)
    try:
        if args.command == "synthetic":
            generate_synthetic(args.out, args.students, args.seed)
            print("Đã tạo snapshot synthetic để kiểm tra pipeline.")
        else:
            config = load_config(args.config)
            registry = MlflowRunRegistry(config.registry, config.experiment_name)
            result = run_calibration(config, registry, args.allow_dirty)
            counts = ", ".join(f"{stage}={count}" for stage, count in result.stage_counts.items())
            outcome = "đạt" if result.quality_gate_passed else "trượt"
            evidence = (
                "Dữ liệu synthetic, chỉ dùng kiểm tra pipeline."
                if result.dataset_source == "synthetic"
                else f"Benchmark nghiên cứu, nguồn {result.dataset_source}."
            )
            print(f"Run {result.run_id}. Gate thống kê {outcome}. Số câu theo bậc {counts}.")
            if result.model_version is not None:
                print(f"Đã đăng ký ứng viên teachmate-irt/{result.model_version}.")
            print(f"{evidence} Phát hành bị chặn. Xem lý do trong báo cáo MLflow.")
    except ExperimentError as error:
        print(f"[{error.code}] {error}", file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main())
