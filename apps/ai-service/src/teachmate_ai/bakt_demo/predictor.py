"""Demo predictor: BAKT (ensemble + calibration [+ stacking with IRT]) for the next item,
hierarchical IRT for mastery per topic. Must reproduce the research bakt/serve.py numbers (golden test).
"""

import hashlib
import json
import math
import os
from dataclasses import dataclass
from pathlib import Path

import numpy as np
import torch

from .irt import GRID, TopicPosterior, p_correct
from .network import BaktNoId

BUNDLE_ENV = "TEACHMATE_BAKT_BUNDLE"
DEFAULT_BUNDLE = Path(__file__).resolve().parents[3] / "models" / "bakt-noid-eedi-demo-v1"


def bundle_dir() -> Path | None:
    """TEACHMATE_BAKT_BUNDLE if set, else the bundle shipped in apps/ai-service/models (if present)."""
    value = os.environ.get(BUNDLE_ENV)
    if value:
        return Path(value)
    return DEFAULT_BUNDLE if (DEFAULT_BUNDLE / "bundle.json").is_file() else None


FEATURE_ORDER = ("elapsed_log", "elapsed_missing", "confidence", "confidence_missing")


class BundleError(RuntimeError):
    pass


@dataclass(frozen=True)
class Answer:
    topic_id: int
    b: float
    correct: int
    elapsed_minutes: float | None = None
    confidence: float | None = None


def _sigmoid(z: float) -> float:
    return 1.0 / (1.0 + math.exp(-z))


def _logit(p: float) -> float:
    p = min(max(p, 1e-7), 1 - 1e-7)
    return math.log(p) - math.log1p(-p)


class DemoPredictor:
    def __init__(self, bundle: dict, members: list[BaktNoId]) -> None:
        if tuple(bundle["features"]["order"]) != FEATURE_ORDER:
            raise BundleError("Bundle dùng thứ tự đặc trưng khác với code này.")
        self.bundle = bundle
        self.members = [m.eval() for m in members]
        self.n_topics = int(bundle["architecture"]["n_topics"])
        self.cap = float(bundle["features"]["elapsed_cap_min"])
        self.level_b = {k: float(v) for k, v in bundle["level_b"].items()}
        self.rho = float(bundle["rho"])
        self.calib = bundle["calibration"]
        self.stacking = bundle.get("stacking")
        self.topic_names = {int(t["topic_id"]): t["name"] for t in bundle["topics"]}

    # ------------------------------------------------------------------ loading
    @classmethod
    def from_directory(cls, directory: Path) -> "DemoPredictor":
        bundle = json.loads((directory / "bundle.json").read_text(encoding="utf-8"))
        arch = bundle["architecture"]
        if arch["model"] != "bakt-noid":
            raise BundleError(f"Cần model bakt-noid, bundle có {arch['model']!r}.")
        members = []
        for member in bundle["members"]:
            path = directory / member["file"]
            if hashlib.sha256(path.read_bytes()).hexdigest() != member["sha256"]:
                raise BundleError(f"Sai sha256 của {member['file']}.")
            network = BaktNoId(arch["n_topics"], arch["n_feats"], arch["emb_dim"], arch["hidden"])
            network.load_state_dict(torch.load(path, map_location="cpu", weights_only=True))
            members.append(network)
        return cls(bundle, members)

    @classmethod
    def from_env(cls) -> "DemoPredictor | None":
        directory = bundle_dir()
        return cls.from_directory(directory) if directory else None

    # ------------------------------------------------------------------ inputs
    def difficulty(self, b: float | None, level: str | None) -> float:
        if b is not None:
            return float(b)
        if level in self.level_b:
            return self.level_b[level]
        raise ValueError("Mỗi câu cần 'b' hoặc 'level' (easy/medium/hard).")

    def _check_topic(self, topic_id: int) -> None:
        if not 1 <= topic_id <= self.n_topics:
            raise ValueError(f"topic_id phải trong 1..{self.n_topics}.")

    def _features(self, a: Answer) -> list[float]:
        if a.elapsed_minutes is None:
            elapsed, elapsed_missing = 0.0, 1.0
        else:
            elapsed = math.log1p(min(max(a.elapsed_minutes, 0.0), self.cap)) / math.log1p(self.cap)
            elapsed_missing = 0.0
        if a.confidence is None:
            confidence, confidence_missing = 0.0, 1.0
        else:
            confidence, confidence_missing = min(max(a.confidence, 0.0), 1.0), 0.0
        return [elapsed, elapsed_missing, confidence, confidence_missing]

    # ------------------------------------------------------------------ predict
    def predict(
        self, history: list[Answer], next_topic: int | None = None, next_b: float | None = None
    ) -> dict:
        for a in history:
            self._check_topic(a.topic_id)
        if next_topic is not None:
            self._check_topic(next_topic)
        b_ref = self.level_b["medium"]

        posterior = TopicPosterior(self.n_topics, self.rho)
        trajectory = []
        for a in history:
            posterior.update(a.topic_id - 1, a.b, a.correct)
            trajectory.append(self._mastery_pct(posterior.posterior(), b_ref))
        post = posterior.posterior()
        mean = post @ GRID
        sd = np.sqrt(np.maximum(post @ GRID**2 - mean**2, 0.0))
        pct = self._mastery_pct(post, b_ref)
        counts = {k: sum(a.topic_id == k for a in history) for k in range(1, self.n_topics + 1)}
        mastery = [
            {
                "topic_id": k + 1,
                "topic": self.topic_names.get(k + 1, str(k + 1)),
                "theta": round(float(mean[k]), 4),
                "theta_sd": round(float(sd[k]), 4),
                "mastery_pct": pct[k],
                "n_answered": counts[k + 1],
            }
            for k in range(self.n_topics)
        ]
        p_irt = p_correct(post[next_topic - 1], next_b) if next_topic is not None else None
        out = {"mastery": mastery, "trajectory": trajectory, "p_next_irt": p_irt}
        if not history:
            return out | {
                "p_next": p_irt,
                "p_next_bakt": None,
                "p_next_source": "irt1pl-hier" if p_irt is not None else None,
            }

        topic = torch.tensor([a.topic_id - 1 for a in history])
        b = torch.tensor([a.b for a in history], dtype=torch.float32)
        correct = torch.tensor([int(a.correct) for a in history])
        feats = torch.tensor([self._features(a) for a in history], dtype=torch.float32)
        nt = torch.tensor(next_topic - 1) if next_topic is not None else None
        nb = torch.tensor(next_b, dtype=torch.float32) if next_topic is not None else None
        logits = [m.predict(topic, b, correct, feats, nt, nb)[0] for m in self.members]
        if next_topic is None:
            return out | {"p_next": None, "p_next_bakt": None, "p_next_source": None}
        z = float(torch.stack(logits).mean())
        p_bakt = _sigmoid(self.calib["a"] * z + self.calib["c"])
        out |= {"p_next": p_bakt, "p_next_bakt": p_bakt, "p_next_source": "bakt"}
        if self.stacking:
            switch = next_topic != history[-1].topic_id
            out |= {"p_next": self._stack(p_bakt, p_irt, switch), "p_next_source": "stack"}
        return out

    @staticmethod
    def _mastery_pct(post: np.ndarray, b_ref: float) -> list[float]:
        p = (post / (1.0 + np.exp(-(GRID[None, :] - b_ref)))).sum(1)
        return [round(100.0 * float(x), 1) for x in p]

    def _stack(self, p_bakt: float, p_irt: float, switch: bool) -> float:
        zb, zi, s = _logit(p_bakt), _logit(p_irt), float(switch)
        x = [zb, zi] + ([s, s * zb, s * zi] if self.stacking["candidate"] == "S2" else [])
        return _sigmoid(self.stacking["intercept"] + sum(w * v for w, v in zip(self.stacking["coef"], x)))
