"""'Training' the demo CAT = calibrating its item bank (plan BAKT-CAT §4.3, §6.2).

There are no real answers to the 36 demo items yet, so the pipeline is proven on synthetic answers:

    synth   hidden b = b(level) + N(0, sd^2) per item, theta ~ N(0, 1), every student answers the whole bank
            (fixed form, like a pilot). Writes an irt-calibrate snapshot (parquet + manifest, source=synthetic),
            the hidden b, and an irt-calibrate config.
    (run)   uv run irt-calibrate run --config <out>/irt-config.yaml        <- the product pipeline (TM-91/93),
            logged in the local MLflow (.research/mlflow.db)
    export  reads calibration.json of the latest run of that experiment, checks it against the hidden b
            (acceptance: correlation > 0.9, RMSE < 0.3) and writes item_params.json next to bundle.json.
            The demo API uses those b instead of the three level values when the file is present.

The outputs live in the bundle directory (outside this repo): the hidden b are anchored on the bundle's
level->b map, which comes from Eedi. Synthetic numbers prove the pipeline, not the real difficulty of an item.

    uv run python -m teachmate_ai.bakt_demo.bank_calibration synth  --bundle <dir> --students 2000 --seed 42
    uv run irt-calibrate run --config <dir>/calibration/irt-config.yaml [--allow-dirty]
    uv run python -m teachmate_ai.bakt_demo.bank_calibration export --bundle <dir>
"""

from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path

import numpy as np
import pandas as pd
import yaml

from ..irt.responses import VERSION
from ..kt.dataset import COLUMNS, write_manifest
from .practice import DEFAULT_ITEMS, ItemBank

EXPERIMENT = "bakt-demo-bank-synthetic"
MIN_CORR, MAX_RMSE = 0.9, 0.3
PARAMS_FILE = "item_params.json"


def bank_sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def synth(bundle: Path, items_path: Path, students: int, seed: int, sd: float) -> Path:
    level_b = json.loads((bundle / "bundle.json").read_text(encoding="utf-8"))["level_b"]
    bank = ItemBank.load(items_path)
    items = list(bank.items.values())
    out = bundle / "calibration"
    data_dir = out / f"synthetic-responses-s{seed}"
    if data_dir.exists():
        raise SystemExit(f"{data_dir} đã tồn tại; chọn seed khác hoặc xóa thư mục.")
    rng = np.random.default_rng(seed)
    hidden = {it["id"]: float(level_b[it["level"]] + rng.normal(0.0, sd)) for it in items}
    theta = rng.standard_normal(students)
    b = np.array([hidden[it["id"]] for it in items])
    correct = rng.random((students, len(items))) < 1.0 / (1.0 + np.exp(-(theta[:, None] - b[None, :])))
    rows = [
        (
            f"synthetic-{s:06}",
            it["id"],
            f"topic-{it['topicId']}",
            1_700_000_000_000 + s * 100 + j,
            int(correct[s, j]),
            1,
        )
        for s in range(students)
        for j, it in enumerate(items)
    ]
    data_dir.mkdir(parents=True)
    path = data_dir / "interactions.parquet"
    pd.DataFrame(rows, columns=(*COLUMNS, VERSION)).to_parquet(path, engine="pyarrow", index=False)
    write_manifest(path, "synthetic", "CC0-1.0", "single")
    (out / "hidden_b.json").write_text(
        json.dumps(
            {
                "bankVersion": bank.version,
                "bankSha256": bank_sha(items_path),
                "seed": seed,
                "sd": sd,
                "students": students,
                "levelB": level_b,
                "b": hidden,
            },
            indent=2,
        ),
        encoding="utf-8",
    )
    config = {
        "experiment_name": EXPERIMENT,
        "seed": seed,
        "dataset": {"path": str(path), "manifest_path": str(path.with_suffix(".manifest.json"))},
        "registry": {"tracking_uri": "sqlite:///.research/mlflow.db", "registered_model_prefix": "irt"},
        "prior": {"difficulty": 0.0, "pseudo_correct": 0.5, "pseudo_incorrect": 0.5},
        "estimation": {
            "quadrature_points": 41,
            "max_iterations": 500,
            "tolerance": 0.0001,
            "bootstrap_replicates": 8,
        },
        "gates": yaml.safe_load(
            (Path(__file__).resolve().parents[3] / "configs/irt/synthetic-smoke.yaml").read_text(
                encoding="utf-8"
            )
        )["gates"]
        | {"policy_version": "bakt-demo-synthetic-v1"},
    }
    (out / "irt-config.yaml").write_text(
        yaml.safe_dump(config, allow_unicode=True, sort_keys=False), encoding="utf-8"
    )
    return out


def latest_calibration(tracking_uri: str = "sqlite:///.research/mlflow.db") -> tuple[str, dict]:
    from mlflow.tracking import MlflowClient

    client = MlflowClient(tracking_uri=tracking_uri)
    exp = client.get_experiment_by_name(EXPERIMENT)
    if exp is None:
        raise SystemExit(f"Chưa có run nào trong experiment {EXPERIMENT}; chạy irt-calibrate trước.")
    runs = client.search_runs(
        [exp.experiment_id],
        "attributes.status = 'FINISHED'",
        order_by=["attributes.start_time DESC"],
        max_results=1,
    )
    if not runs:
        raise SystemExit("Không có run hoàn tất.")
    run = runs[0]
    local = client.download_artifacts(run.info.run_id, "model/calibration.json")
    return run.info.run_id, json.loads(Path(local).read_text(encoding="utf-8"))


def export(bundle: Path, items_path: Path) -> dict:
    hidden = json.loads((bundle / "calibration" / "hidden_b.json").read_text(encoding="utf-8"))
    if hidden["bankSha256"] != bank_sha(items_path):
        raise SystemExit("Bộ câu đã đổi từ lúc sinh dữ liệu; chạy lại synth.")
    run_id, cal = latest_calibration()
    est = {it["questionId"]: it for it in cal["items"]}
    ids = list(hidden["b"])
    missing = [i for i in ids if i not in est]
    if missing:
        raise SystemExit(f"Thiếu câu trong kết quả hiệu chỉnh: {missing}")
    b_true = np.array([hidden["b"][i] for i in ids])
    b_hat = np.array([est[i]["difficulty"] for i in ids])
    corr = float(np.corrcoef(b_true, b_hat)[0, 1])
    rmse = float(np.sqrt(np.mean((b_hat - b_true) ** 2)))
    bias = float(np.mean(b_hat - b_true))
    level_b = hidden["levelB"]
    bank = ItemBank.load(items_path)
    b_level = np.array([level_b[bank.items[i]["level"]] for i in ids])
    rmse_level = float(np.sqrt(np.mean((b_level - b_true) ** 2)))
    passed = corr > MIN_CORR and rmse < MAX_RMSE
    out = {
        "source": "synthetic",
        "note": "pipeline proof on synthetic answers; not the real difficulty of the items",
        "bankVersion": hidden["bankVersion"],
        "bankSha256": hidden["bankSha256"],
        "calibration": {
            "experiment": EXPERIMENT,
            "runId": run_id,
            "calibrationId": cal["calibrationId"],
            "qualityGate": cal["qualityGate"]["status"],
            "stageCounts": cal["stageCounts"],
        },
        "acceptance": {
            "min_corr": MIN_CORR,
            "max_rmse": MAX_RMSE,
            "corr": round(corr, 4),
            "rmse": round(rmse, 4),
            "bias": round(bias, 4),
            "rmse_three_levels": round(rmse_level, 4),
            "passed": passed,
        },
        "items": {
            i: {
                "b": round(float(est[i]["difficulty"]), 4),
                "bHidden": round(hidden["b"][i], 4),
                "level": bank.items[i]["level"],
                "stage": est[i]["stage"],
                "irtGate": est[i]["irtGateStatus"],
                "se": (est[i].get("standardErrors") or {}).get("difficulty"),
            }
            for i in ids
        },
    }
    (bundle / PARAMS_FILE).write_text(json.dumps(out, indent=2, ensure_ascii=False), encoding="utf-8")
    return out


def main() -> None:
    ap = argparse.ArgumentParser(description="Calibrate the demo item bank (synthetic answers).")
    sub = ap.add_subparsers(dest="cmd", required=True)
    s = sub.add_parser("synth")
    s.add_argument("--bundle", type=Path, required=True)
    s.add_argument("--items", type=Path, default=DEFAULT_ITEMS)
    s.add_argument("--students", type=int, default=2000)
    s.add_argument("--seed", type=int, default=42)
    s.add_argument("--sd", type=float, default=0.5)
    e = sub.add_parser("export")
    e.add_argument("--bundle", type=Path, required=True)
    e.add_argument("--items", type=Path, default=DEFAULT_ITEMS)
    a = ap.parse_args()
    if a.cmd == "synth":
        out = synth(a.bundle, a.items, a.students, a.seed, a.sd)
        print(f"wrote {out} (config: {out / 'irt-config.yaml'})")
    else:
        res = export(a.bundle, a.items)
        print(json.dumps(res["acceptance"] | {"qualityGate": res["calibration"]["qualityGate"]}, indent=1))


if __name__ == "__main__":
    main()
