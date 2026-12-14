"""Adaptive practice for the demo: demo item bank + grading + MI-own selection + BAKT/IRT prediction.

Stateless: the client sends what it has answered (item id, chosen option, seconds spent, optional confidence);
grading is done here from the bank's answer key, so the client never sees answers before submitting.
"""

import json
import math
from dataclasses import dataclass
from pathlib import Path

import numpy as np

from .cat import mi_own, weak_probability
from .irt import TopicPosterior
from .predictor import Answer, DemoPredictor

DEFAULT_ITEMS = Path(__file__).resolve().parents[3] / "configs" / "bakt-demo" / "items-v1.json"


@dataclass(frozen=True)
class Response:
    item_id: str
    choice: int
    seconds: float | None = None
    confidence: float | None = None


class ItemBank:
    def __init__(self, data: dict) -> None:
        self.version = data["version"]
        self.topics = {int(t["topicId"]): t["name"] for t in data["topics"]}
        self.items = {it["id"]: it for it in data["items"]}

    @classmethod
    def load(cls, path: Path = DEFAULT_ITEMS) -> "ItemBank":
        return cls(json.loads(path.read_text(encoding="utf-8")))

    def public(self, item: dict, level_b: dict[str, float]) -> dict:
        return {
            "id": item["id"],
            "topicId": item["topicId"],
            "topic": self.topics[item["topicId"]],
            "level": item["level"],
            "b": level_b[item["level"]],
            "stem": item["stem"],
            "options": item["options"],
        }


def minutes(seconds: float | None) -> float | None:
    """Eedi timing is per whole minute (answer timestamps at minute resolution), so time is floored to minutes."""
    return None if seconds is None else float(math.floor(max(seconds, 0.0) / 60.0))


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
                item["topicId"], predictor.level_b[item["level"]], correct, minutes(r.seconds), r.confidence
            )
        )

    tau = predictor.level_b["medium"]
    posterior = TopicPosterior(predictor.n_topics, predictor.rho)
    for a in history:
        posterior.update(a.topic_id - 1, a.b, a.correct)
    post = posterior.posterior()
    weak = weak_probability(post, tau)

    candidates = [it for it in bank.items.values() if it["id"] not in seen]
    chosen = None
    if candidates and len(history) < max_items:
        scores = mi_own(
            post,
            np.array([it["topicId"] - 1 for it in candidates]),
            np.array([predictor.level_b[it["level"]] for it in candidates]),
            tau,
        )
        best = int(np.argmax(scores))  # ties -> first in bank order (deterministic)
        chosen = candidates[best]
        score = float(scores[best])

    nxt = (chosen["topicId"], predictor.level_b[chosen["level"]]) if chosen else (None, None)
    out = predictor.predict(history, *nxt)
    for m in out["mastery"]:
        m["topic"] = bank.topics.get(m["topic_id"], m["topic"])
        m["weak_prob"] = round(float(weak[m["topic_id"] - 1]), 4)
    return out | {
        "graded": graded,
        "tau": tau,
        "done": chosen is None,
        "next_item": bank.public(chosen, predictor.level_b) if chosen else None,
        "selection": {"method": "MI-own", "score": score} if chosen else None,
    }
