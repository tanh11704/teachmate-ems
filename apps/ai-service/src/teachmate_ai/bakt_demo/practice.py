"""Adaptive practice for the demo: demo item bank + grading + MI-own selection + BAKT/IRT prediction.

Stateless: the client sends what it has answered (item id, chosen option, seconds spent, optional confidence);
grading is done here from the bank's answer key, so the client never sees answers before submitting.
"""

import hashlib
import json
import math
import os
from dataclasses import dataclass
from pathlib import Path

import numpy as np

from .cat import mi_own, weak_probability
from .irt import TopicPosterior
from .predictor import BUNDLE_ENV, Answer, DemoPredictor

DEFAULT_ITEMS = Path(__file__).resolve().parents[3] / "configs" / "bakt-demo" / "items-v1.json"


@dataclass(frozen=True)
class Response:
    item_id: str
    choice: int
    seconds: float | None = None
    confidence: float | None = None


PARAMS_FILE = "item_params.json"


class ItemBank:
    def __init__(self, data: dict, item_b: dict[str, float] | None = None, b_source: str = "level") -> None:
        self.version = data["version"]
        self.topics = {int(t["topicId"]): t["name"] for t in data["topics"]}
        self.items = {it["id"]: it for it in data["items"]}
        self.item_b = item_b or {}
        self.b_source = b_source

    @classmethod
    def load(cls, path: Path = DEFAULT_ITEMS) -> "ItemBank":
        return cls(json.loads(path.read_text(encoding="utf-8")))

    @classmethod
    def calibrated(cls, params_path: Path, path: Path = DEFAULT_ITEMS) -> "ItemBank":
        """Bank whose b come from a calibration run (bank_calibration export). Refuses a stale or failed file."""
        params = json.loads(params_path.read_text(encoding="utf-8"))
        if params["bankSha256"] != hashlib.sha256(path.read_bytes()).hexdigest():
            raise ValueError(
                "item_params.json được hiệu chỉnh cho một bộ câu khác; chạy lại bank_calibration."
            )
        if not params["acceptance"]["passed"]:
            raise ValueError("Kết quả hiệu chỉnh chưa đạt nghiệm thu; không dùng.")
        b = {i: float(v["b"]) for i, v in params["items"].items()}
        bank = cls(json.loads(path.read_text(encoding="utf-8")), b, f"calibrated-{params['source']}")
        missing = set(bank.items) - set(b)
        if missing:
            raise ValueError(f"Thiếu b cho các câu {sorted(missing)}.")
        return bank

    @classmethod
    def from_env(cls) -> "ItemBank":
        """Calibrated b if the bundle in TEACHMATE_BAKT_BUNDLE has item_params.json, else the three level values."""
        bundle = os.environ.get(BUNDLE_ENV)
        params = Path(bundle) / PARAMS_FILE if bundle else None
        return cls.calibrated(params) if params and params.is_file() else cls.load()

    def b(self, item: dict, level_b: dict[str, float]) -> float:
        return self.item_b.get(item["id"], level_b[item["level"]])

    def public(self, item: dict, level_b: dict[str, float]) -> dict:
        return {
            "id": item["id"],
            "topicId": item["topicId"],
            "topic": self.topics[item["topicId"]],
            "level": item["level"],
            "b": self.b(item, level_b),
            "stem": item["stem"],
            "options": item["options"],
        }


def minutes(seconds: float | None) -> float | None:
    """Eedi timing is per whole minute (answer timestamps at minute resolution), so time is floored to minutes."""
    return None if seconds is None else float(math.floor(max(seconds, 0.0) / 60.0))


def select_next(
    post: np.ndarray, candidates: list[dict], b: list[float], tau: float
) -> tuple[dict | None, float]:
    """MI-own pick among unanswered items; ties go to the first in bank order (deterministic).

    Shared by the API (next_step) and the offline simulation (cat_sim), so both run the same rule.
    """
    if not candidates:
        return None, 0.0
    scores = mi_own(
        post,
        np.array([it["topicId"] - 1 for it in candidates]),
        np.asarray(b, dtype=float),
        tau,
    )
    best = int(np.argmax(scores))
    return candidates[best], float(scores[best])


def next_step(predictor: DemoPredictor, bank: ItemBank, responses: list[Response], max_items: int) -> dict:
    graded, history = [], []
    seen = set()
    for r in responses:
        item = bank.items.get(r.item_id)
        if item is None:
            raise ValueError(f"Không có câu {r.item_id!r} trong bộ câu demo.")
        if r.item_id in seen:
            raise ValueError(f"Câu {r.item_id!r} bị gửi hai lần.")
        if not 0 <= r.choice < len(item["options"]):
            raise ValueError(f"Lựa chọn không hợp lệ cho câu {r.item_id!r}.")
        seen.add(r.item_id)
        correct = int(r.choice == item["answer"])
        graded.append({"itemId": r.item_id, "correct": bool(correct), "answer": item["answer"]})
        history.append(
            Answer(
                item["topicId"], bank.b(item, predictor.level_b), correct, minutes(r.seconds), r.confidence
            )
        )

    tau = predictor.level_b["medium"]
    posterior = TopicPosterior(predictor.n_topics, predictor.rho)
    for a in history:
        posterior.update(a.topic_id - 1, a.b, a.correct)
    post = posterior.posterior()
    weak = weak_probability(post, tau)

    chosen, score = None, 0.0
    if len(history) < max_items:
        candidates = [it for it in bank.items.values() if it["id"] not in seen]
        b = [bank.b(it, predictor.level_b) for it in candidates]
        chosen, score = select_next(post, candidates, b, tau)

    nxt = (chosen["topicId"], bank.b(chosen, predictor.level_b)) if chosen else (None, None)
    out = predictor.predict(history, *nxt)
    for m in out["mastery"]:
        m["topic"] = bank.topics.get(m["topic_id"], m["topic"])
        m["weak_prob"] = round(float(weak[m["topic_id"] - 1]), 4)
    return out | {
        "graded": graded,
        "tau": tau,
        "difficulty_source": bank.b_source,
        "done": chosen is None,
        "next_item": bank.public(chosen, predictor.level_b) if chosen else None,
        "selection": {"method": "MI-own", "score": score} if chosen else None,
    }
