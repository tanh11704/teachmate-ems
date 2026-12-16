"""Offline check of the deployed CAT on the deployed item bank (no network, no BAKT weights needed).

Simulated students answer the 36 demo items; after every item we record how well the topic posterior flags
the truly weak topics. It runs the SAME code as the API: TopicPosterior (irt.py), weak_probability (cat.py)
and select_next (practice.py).

    uv run python -m teachmate_ai.bakt_demo.cat_sim --bundle <dir> --out <dir>

World (as in the research simulator cat_engine.simulate):
    theta_ik = sqrt(rho) g_i + sqrt(1 - rho) e_ik,  g, e ~ N(0, 1);  weak_k = theta_ik < tau,  tau = b(medium)
    P(correct) = sigmoid(theta_ik - b_true(item)),  b_true = the hidden b of bank_calibration synth
What the CAT believes the difficulty is (scenario):
    level       the three level values (no calibration)
    calibrated  b from irt-calibrate (item_params.json): what the demo runs
    oracle      the hidden b itself (upper bound)
Policies: MI-own (deployed), Balanced (topics in turn, item nearest to tau first: a fixed-form baseline),
Random. Common random numbers: a student meets the same ability and coin flips everywhere.

Rules fixed before running:
  max items   the smallest L at which MI-own's F1 (calibrated) reaches 95% of its F1 after the whole bank
  quota       research default l_k = max(1, floor(0.7 L / K)), u_k = ceil(1.5 L / K); the demo does not
              enforce it, so the share of sessions outside it is reported
"""

from __future__ import annotations

import argparse
import hashlib
import json
import math
import subprocess
from pathlib import Path

import numpy as np

from .cat import weak_probability
from .irt import TopicPosterior
from .practice import DEFAULT_ITEMS, PARAMS_FILE, ItemBank, select_next

POLICIES = ("MI-own", "Balanced", "Random")
SCENARIOS = ("level", "calibrated", "oracle")
RULE = "smallest L where MI-own F1 (calibrated) >= 0.95 x its F1 after the whole bank"


def _auc(score: np.ndarray, label: np.ndarray) -> float:
    pos, neg = int(label.sum()), int((~label).sum())
    if pos == 0 or neg == 0:
        return float("nan")
    order = np.argsort(score, kind="mergesort")
    s = score[order]
    ranks = np.empty(len(s))
    i = 0
    while i < len(s):  # average ranks over ties
        j = i
        while j + 1 < len(s) and s[j + 1] == s[i]:
            j += 1
        ranks[order[i : j + 1]] = (i + j) / 2 + 1
        i = j + 1
    return float((ranks[label].sum() - pos * (pos + 1) / 2) / (pos * neg))


def _f1(flag: np.ndarray, label: np.ndarray) -> tuple[float, float, float]:
    tp = float((flag & label).sum())
    prec = tp / max(int(flag.sum()), 1)
    rec = tp / max(int(label.sum()), 1)
    return (2 * prec * rec / (prec + rec) if prec + rec else 0.0), prec, rec


def quota(length: int, k: int) -> tuple[int, int]:
    return max(1, math.floor(0.7 * length / k)), math.ceil(1.5 * length / k)


def run_student(items, b_model, rho, tau, theta, b_true, coins, policy, rng):
    """q after 0..J answers, shape (J+1, K), and the topic of each asked item. b_model[j]: what the CAT believes."""
    k = len(theta)
    post_obj = TopicPosterior(k, rho)
    unused = list(items)
    qs = [weak_probability(post_obj.posterior(), tau)]
    asked = []
    turn = 0
    while unused:
        post = post_obj.posterior()
        if policy == "MI-own":
            item, _ = select_next(post, unused, [b_model[it["_j"]] for it in unused], tau)
        elif policy == "Random":
            item = unused[int(rng.integers(len(unused)))]
        else:  # Balanced: next topic in turn that still has items; item closest to tau first
            topics = {it["topicId"] for it in unused}
            t = next(x for x in [((turn + d) % k) + 1 for d in range(k)] if x in topics)
            turn = t % k
            item = min(
                (it for it in unused if it["topicId"] == t), key=lambda it: abs(b_model[it["_j"]] - tau)
            )
        unused.remove(item)
        j, topic = item["_j"], item["topicId"] - 1
        correct = int(coins[j] < 1.0 / (1.0 + np.exp(-(theta[topic] - b_true[j]))))
        post_obj.update(topic, b_model[j], correct)
        qs.append(weak_probability(post_obj.posterior(), tau))
        asked.append(topic)
    return np.array(qs), np.array(asked)


def simulate(
    bank: ItemBank,
    level_b: dict,
    rho: float,
    b_hidden: dict,
    b_cal: dict,
    n_students: int,
    seed: int,
    scenarios=SCENARIOS,
    policies=POLICIES,
):
    items = [dict(it, _j=j) for j, it in enumerate(bank.items.values())]
    k = len(bank.topics)
    tau = level_b["medium"]
    b_true = np.array([b_hidden[it["id"]] for it in items])
    beliefs = {
        "level": np.array([level_b[it["level"]] for it in items]),
        "calibrated": np.array([b_cal[it["id"]] for it in items]),
        "oracle": b_true,
    }
    rng = np.random.default_rng(seed)
    g = rng.standard_normal(n_students)
    theta = np.sqrt(rho) * g[:, None] + np.sqrt(1 - rho) * rng.standard_normal((n_students, k))
    coins = rng.random((n_students, len(items)))
    weak = theta < tau
    rows, alloc, keep = [], [], {}
    for scenario in scenarios:
        for policy in policies:
            prng = np.random.default_rng([seed, POLICIES.index(policy)])
            q = np.empty((n_students, len(items) + 1, k))
            asked = np.empty((n_students, len(items)), dtype=int)
            for i in range(n_students):
                q[i], asked[i] = run_student(
                    items, beliefs[scenario], rho, tau, theta[i], b_true, coins[i], policy, prng
                )
            keep[(scenario, policy)] = (q, asked)
            for L in range(len(items) + 1):
                ql, lab = q[:, L, :].ravel(), weak.ravel()
                f1, prec, rec = _f1(ql > 0.5, lab)
                outside = 0.0
                if L:
                    lo, hi = quota(L, k)
                    counts = np.stack([(asked[:, :L] == t).sum(1) for t in range(k)], 1)
                    outside = float(((counts < lo) | (counts > hi)).any(1).mean())
                rows.append(
                    {
                        "scenario": scenario,
                        "policy": policy,
                        "L": L,
                        "f1": f1,
                        "precision": prec,
                        "recall": rec,
                        "auc": _auc(ql, lab),
                        "brier": float(((ql - lab) ** 2).mean()),
                        "quota_outside": outside,
                    }
                )
            dist = np.abs(theta - tau)
            for L in (6, 12, 15, 18, 24):
                counts = np.stack([(asked[:, :L] == t).sum(1) for t in range(k)], 1)
                for lo_, hi_, name in ((0, 0.5, "<0.5"), (0.5, 1.0, "0.5-1"), (1.0, 99, ">1")):
                    m = (dist >= lo_) & (dist < hi_)
                    alloc.append(
                        {
                            "scenario": scenario,
                            "policy": policy,
                            "L": L,
                            "distance": name,
                            "items_per_topic": float(counts[m].mean()) if m.any() else float("nan"),
                            "n": int(m.sum()),
                        }
                    )
    return rows, alloc, keep, weak


def bootstrap_diff(keep, weak, a: tuple, b: tuple, L: int, n_boot: int = 200, seed: int = 0) -> list[float]:
    qa, qb = keep[a][0][:, L, :], keep[b][0][:, L, :]
    rng = np.random.default_rng(seed)
    n = len(weak)
    diffs = []
    for _ in range(n_boot):
        idx = rng.integers(0, n, n)
        diffs.append(_f1(qa[idx] > 0.5, weak[idx])[0] - _f1(qb[idx] > 0.5, weak[idx])[0])
    return [float(np.percentile(diffs, 2.5)), float(np.percentile(diffs, 97.5))]


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--bundle", required=True, type=Path)
    ap.add_argument("--items", type=Path, default=DEFAULT_ITEMS)
    ap.add_argument("--out", required=True, type=Path)
    ap.add_argument("--students", type=int, default=3000)
    ap.add_argument("--seed", type=int, default=7)
    ap.add_argument("--current-max-items", type=int, default=15)
    a = ap.parse_args()

    bundle = json.loads((a.bundle / "bundle.json").read_text(encoding="utf-8"))
    level_b, rho = {k: float(v) for k, v in bundle["level_b"].items()}, float(bundle["rho"])
    hidden = json.loads((a.bundle / "calibration" / "hidden_b.json").read_text(encoding="utf-8"))
    bank = ItemBank.calibrated(a.bundle / PARAMS_FILE, a.items)
    rows, alloc, keep, weak = simulate(bank, level_b, rho, hidden["b"], bank.item_b, a.students, a.seed)

    import pandas as pd

    curves = pd.DataFrame(rows)
    a.out.mkdir(parents=True, exist_ok=True)
    curves.to_csv(a.out / "cat_sim_curves.csv", index=False)
    pd.DataFrame(alloc).to_csv(a.out / "cat_sim_alloc.csv", index=False)

    n_items = len(bank.items)
    mi = curves[(curves.scenario == "calibrated") & (curves.policy == "MI-own")].set_index("L")
    full = float(mi.f1.iloc[-1])
    chosen = int(mi.index[mi.f1 >= 0.95 * full][0])
    lengths = sorted({chosen, a.current_max_items})
    cmp = {}
    for L in lengths:
        for other in ("Balanced", "Random"):
            cmp[f"L={L}|MI-own - {other}|calibrated"] = bootstrap_diff(
                keep, weak, ("calibrated", "MI-own"), ("calibrated", other), L
            )
        cmp[f"L={L}|calibrated - level|MI-own"] = bootstrap_diff(
            keep, weak, ("calibrated", "MI-own"), ("level", "MI-own"), L
        )
        cmp[f"L={L}|oracle - calibrated|MI-own"] = bootstrap_diff(
            keep, weak, ("oracle", "MI-own"), ("calibrated", "MI-own"), L
        )
    root = Path(__file__).resolve().parents[4]

    def git(*c: str) -> str:
        return subprocess.run(["git", *c], cwd=root, capture_output=True, text=True).stdout.strip()

    summary = {
        "note": "simulation of the deployed demo CAT; synthetic students, not a field result",
        "bundle": bundle["name"],
        "rho": rho,
        "level_b": level_b,
        "tau": level_b["medium"],
        "bank": {
            "version": bank.version,
            "items": n_items,
            "topics": len(bank.topics),
            "sha256": hashlib.sha256(a.items.read_bytes()).hexdigest(),
            "difficulty_source": bank.b_source,
        },
        "students": a.students,
        "seed": a.seed,
        "policies": list(POLICIES),
        "scenarios": list(SCENARIOS),
        "weak_share": float(weak.mean()),
        "rule": RULE,
        "f1_full_bank": full,
        "chosen_max_items": chosen,
        "current_max_items": a.current_max_items,
        "quota_rule": "l = max(1, floor(0.7 L / K)), u = ceil(1.5 L / K)",
        "quota_at": {f"L={L}": list(quota(L, len(bank.topics))) for L in lengths},
        "f1_diff_ci95": cmp,
        "code": {
            "repo": "teachmate-ems",
            "commit": git("rev-parse", "--short", "HEAD"),
            "dirty": bool(git("status", "--porcelain", "--", "apps/ai-service/src")),
            "module": "teachmate_ai.bakt_demo.cat_sim",
        },
    }
    (a.out / "cat_sim_summary.json").write_text(
        json.dumps(summary, indent=2, ensure_ascii=False), encoding="utf-8"
    )
    keys = ("weak_share", "f1_full_bank", "chosen_max_items", "f1_diff_ci95")
    print(json.dumps({k: summary[k] for k in keys}, indent=1))


if __name__ == "__main__":
    main()
