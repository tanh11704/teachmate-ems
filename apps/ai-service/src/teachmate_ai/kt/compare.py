"""Paired comparison of KT runs on the same test targets, with student-level bootstrap CIs.

Reads the latest FINISHED run of each model in a config's MLflow experiment and its test_predictions.npz
(written by the runner). All runs must share the split and target keys. Students are resampled with
replacement, because answers of one student are not independent.
"""

import json
import tempfile
from pathlib import Path

import numpy as np
from sklearn.metrics import log_loss, roc_auc_score

from .config import ExperimentConfig
from .errors import ConfigError, SplitLeakageError
from .registry import MlflowRunRegistry

ARTIFACT = "test_predictions.npz"


def ece(labels: np.ndarray, probabilities: np.ndarray, bins: int = 15) -> float:
    edges = np.linspace(0, 1, bins + 1)
    which = np.clip(np.digitize(probabilities, edges[1:-1]), 0, bins - 1)
    total = 0.0
    for b in range(bins):
        m = which == b
        if m.any():
            total += m.mean() * abs(labels[m].mean() - probabilities[m].mean())
    return float(total)


def _latest_runs(config: ExperimentConfig, models: list[str]) -> dict[str, tuple[str, dict]]:
    client = MlflowRunRegistry(config.registry, config.experiment_name).client
    experiment = client.get_experiment_by_name(config.experiment_name)
    if experiment is None:
        raise ConfigError(f"Chưa có experiment {config.experiment_name}.")
    out = {}
    for model in models:
        runs = client.search_runs(
            [experiment.experiment_id],
            filter_string=f"attributes.status = 'FINISHED' and tags.model = '{model}'",
            order_by=["attributes.start_time DESC"],
            max_results=1,
        )
        if not runs:
            raise ConfigError(f"Chưa có run FINISHED cho model {model}.")
        run = runs[0]
        with tempfile.TemporaryDirectory() as temporary:
            path = client.download_artifacts(run.info.run_id, ARTIFACT, temporary)
            data = dict(np.load(path))
        out[model] = (run.info.run_id, {**data, "tags": dict(run.data.tags)})
    return out


def compare_runs(
    config: ExperimentConfig, models: list[str], reference: str, out: Path, n_boot: int = 1000, seed: int = 0
) -> dict:
    if reference not in models:
        models = [*models, reference]
    runs = _latest_runs(config, models)
    keys = runs[reference][1]["keys"]
    labels = runs[reference][1]["labels"].astype(int)
    for model, (_, data) in runs.items():
        if not np.array_equal(data["keys"], keys) or not np.array_equal(data["labels"], labels):
            raise SplitLeakageError(f"Run {model} có target khác run tham chiếu.")
    probs = {m: np.clip(d["probabilities"], 1e-7, 1 - 1e-7) for m, (_, d) in runs.items()}
    students = keys[:, 0]
    order = np.argsort(students, kind="stable")
    uniq, starts = np.unique(students[order], return_index=True)
    groups = np.split(order, starts[1:])
    rng = np.random.default_rng(seed)
    picks = rng.integers(len(uniq), size=(n_boot, len(uniq)))  # same student draws for every model

    def draws():
        for pick in picks:
            yield np.concatenate([groups[i] for i in pick])

    def metric_pair(model: str, rows: np.ndarray) -> tuple[float, float]:
        y = labels[rows]
        return (
            roc_auc_score(y, probs[model][rows]) - roc_auc_score(y, probs[reference][rows]),
            log_loss(y, probs[model][rows], labels=[0, 1])
            - log_loss(y, probs[reference][rows], labels=[0, 1]),
        )

    rows = []
    for model in models:
        p = probs[model]
        row = {
            "model": model,
            "run_id": runs[model][0],
            "auc": float(roc_auc_score(labels, p)),
            "nll": float(log_loss(labels, p)),
            "ece": ece(labels, p),
        }
        if model != reference:
            deltas = np.array([metric_pair(model, d) for d in draws()])
            row["dauc_vs_ref"] = float(row["auc"] - roc_auc_score(labels, probs[reference]))
            row["dauc_ci95"] = [float(v) for v in np.percentile(deltas[:, 0], [2.5, 97.5])]
            row["dnll_vs_ref"] = float(row["nll"] - log_loss(labels, probs[reference]))
            row["dnll_ci95"] = [float(v) for v in np.percentile(deltas[:, 1], [2.5, 97.5])]
        rows.append(row)
    tags = runs[reference][1]["tags"]
    result = {
        "experiment": config.experiment_name,
        "reference": reference,
        "n_targets": int(len(labels)),
        "n_students": int(len(uniq)),
        "n_boot": n_boot,
        "dataset_source": tags.get("dataset_source"),
        "dataset_sha256": tags.get("dataset_sha256"),
        "split_sha256": tags.get("split_sha256"),
        "git_commits": sorted({runs[m][1]["tags"].get("git_commit") for m in models}),
        "reproducible": all(runs[m][1]["tags"].get("reproducible") == "true" for m in models),
        "models": rows,
    }
    out.mkdir(parents=True, exist_ok=True)
    (out / "compare.json").write_text(json.dumps(result, indent=2), encoding="utf-8")
    lines = ["model,auc,nll,ece,dauc_vs_ref,dauc_ci95,dnll_vs_ref,dnll_ci95"]
    for r in rows:
        delta = [f"{r[k]:+.4f}" if k in r else "-" for k in ("dauc_vs_ref", "dnll_vs_ref")]
        ci = [f"[{r[k][0]:+.4f} {r[k][1]:+.4f}]" if k in r else "-" for k in ("dauc_ci95", "dnll_ci95")]
        lines.append(
            f"{r['model']},{r['auc']:.4f},{r['nll']:.4f},{r['ece']:.4f},{delta[0]},{ci[0]},{delta[1]},{ci[1]}"
        )
    (out / "compare.csv").write_text("\n".join(lines) + "\n", encoding="utf-8")
    return result
