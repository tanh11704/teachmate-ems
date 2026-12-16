"""Synthetic TeachMate telemetry for the BAKT pipeline (plan BAKT-CAT §4.2). PIPELINE CHECKS ONLY.

The output has the shape of real TeachMate data, so the same preparation and training run unchanged when
pilot telemetry exists. Numbers trained on it are not scientific results.

Generative model (all parameters are written to the manifest):

  item bank   6 topics x 5 concepts, 20 items per concept; teacher level easy/medium/hard;
              hidden b = level offset (-1/0/+1) + N(0, b_noise^2)
  ability     theta_c = sqrt(rho) g + sqrt(1 - rho) e_c per concept, rho = 0.78
              + learning eta * log(1 + answers on c) - forgetting delta * days since c was last practised
  focus       c ~ Beta(2, 8) per student: with probability c an answer is a rapid guess, P(correct) = 0.25;
              otherwise P(correct) = sigmoid(theta_c - b)
  behaviour   time      rapid guess U(2, 8) s; else lognormal, median 40 s x (1 + 0.5 exp(-(theta - b)^2)),
                        x 1.3 when wrong
              changes   Poisson(0.2 + 0.8 exp(-(theta - b)^2))
              skipped   Bernoulli(0.03 + 0.1 sigmoid(b - theta - 1))
              revisits  Poisson(0.3 skipped + 0.1)
  signal s    with probability s an item's behaviour is drawn as above; otherwise from the same formulas at
              theta - b = 0, not rapid, correct (pure noise). s = 0 is the null dataset: behaviour carries no
              information, so BAKT must not beat its no-behaviour ablation.

Practice mode: each answer is scored when the student leaves the item, so its correctness is available
before the next item opens. Observations use the behavioral_features v1 kinds.
"""

import hashlib
import json
from dataclasses import asdict, dataclass
from datetime import datetime, timezone
from pathlib import Path

import numpy as np
import pandas as pd

from .errors import ConfigError

GENERATOR_VERSION = "synthetic-bakt-v1"
LEVEL_OFFSET = {"easy": -1.0, "medium": 0.0, "hard": 1.0}
# difficulty_index a teacher-assigned level maps to (0..1, higher = harder; ai-service README v1)
LEVEL_INDEX = {"easy": 0.25, "medium": 0.5, "hard": 0.75}
EPOCH_MS = 1_767_225_600_000  # 2026-01-01T00:00:00Z
DAY_MS = 86_400_000
EVENT_COLUMNS = (
    "user_id",
    "attempt_id",
    "item_id",
    "attempt_started_ms",
    "obs_id",
    "kind",
    "occurred_ms",
    "available_ms",
    "value",
)


@dataclass(frozen=True)
class SyntheticBaktParams:
    students: int = 5000
    seed: int = 42
    behavior_signal: float = 1.0
    topics: int = 6
    concepts_per_topic: int = 5
    items_per_concept: int = 20
    b_noise: float = 0.5
    rho: float = 0.78
    learning_eta: float = 0.05
    forgetting_delta: float = 0.01
    focus_beta: tuple[float, float] = (2.0, 8.0)
    attempts: tuple[int, int] = (8, 20)
    items_per_attempt: tuple[int, int] = (10, 30)
    days_between_attempts: tuple[int, int] = (1, 7)

    def check(self) -> None:
        if self.students < 1 or not 0 <= self.seed < 2**32 or not 0 <= self.behavior_signal <= 1:
            raise ConfigError("Cần students >= 1, seed thuộc uint32 và behavior_signal trong [0, 1].")


def _sigmoid(x: float) -> float:
    return 1.0 / (1.0 + np.exp(-x))


def _bank(params: SyntheticBaktParams, rng: np.random.Generator) -> pd.DataFrame:
    rows = []
    for topic in range(params.topics):
        for concept in range(params.concepts_per_topic):
            skill = topic * params.concepts_per_topic + concept
            for index in range(params.items_per_concept):
                level = ("easy", "medium", "hard")[int(rng.integers(3))]
                b = LEVEL_OFFSET[level] + rng.normal(0, params.b_noise)
                rows.append((f"item-{skill:02}-{index:02}", f"concept-{skill:02}", topic, level, b))
    return pd.DataFrame(rows, columns=["item_id", "skill_id", "topic", "level", "hidden_b"])


def _behaviour(
    rng: np.random.Generator, gap: float, rapid: bool, correct: int
) -> tuple[float, int, int, int]:
    """Seconds, answer changes, skipped, revisits for one item. gap = theta - b."""
    near = float(np.exp(-gap * gap))
    if rapid:
        seconds = rng.uniform(2, 8)
    else:
        seconds = float(np.exp(rng.normal(np.log(40 * (1 + 0.5 * near)), 0.5))) * (1.0 if correct else 1.3)
    changes = int(rng.poisson(0.2 + 0.8 * near))
    skipped = int(rng.random() < 0.03 + 0.1 * _sigmoid(-gap - 1))
    revisits = int(rng.poisson(0.3 * skipped + 0.1))
    return max(seconds, 1.0), changes, skipped, revisits


def _iso(ms: int) -> str:
    return (
        datetime.fromtimestamp(ms / 1000, tz=timezone.utc)
        .isoformat(timespec="milliseconds")
        .replace("+00:00", "Z")
    )


def generate_synthetic_bakt(directory: Path, params: SyntheticBaktParams) -> Path:
    """Write events.parquet (behavioral_features observations), items.parquet, truth.parquet, manifest.json."""
    params.check()
    rng = np.random.default_rng(params.seed)
    bank = _bank(params, rng)
    by_topic = {t: bank.index[bank.topic == t].to_numpy() for t in range(params.topics)}
    skills = params.topics * params.concepts_per_topic
    skill_of = bank.skill_id.str.slice(8).astype(int).to_numpy()
    events: list[tuple] = []
    truth: list[tuple] = []

    def emit(user, attempt, item, start, kind, occurred, value=None):
        events.append(
            (user, attempt, item, start, f"{attempt}/{item}/{len(events)}", kind, occurred, occurred, value)
        )

    for student in range(params.students):
        user = f"synthetic-{student:06}"
        g = rng.normal()
        theta0 = np.sqrt(params.rho) * g + np.sqrt(1 - params.rho) * rng.normal(size=skills)
        focus = rng.beta(*params.focus_beta)
        answered = np.zeros(skills)
        last_day = np.full(skills, np.nan)
        clock = EPOCH_MS + int(rng.integers(0, 30)) * DAY_MS + 8 * 3_600_000
        for attempt_no in range(int(rng.integers(params.attempts[0], params.attempts[1] + 1))):
            attempt = f"{user}-a{attempt_no:02}"
            clock += int(rng.integers(*params.days_between_attempts, endpoint=True)) * DAY_MS
            day = (clock - EPOCH_MS) / DAY_MS
            start = clock
            t = start + 1000
            pool = by_topic[int(rng.integers(params.topics))]
            count = min(
                len(pool), int(rng.integers(params.items_per_attempt[0], params.items_per_attempt[1] + 1))
            )
            for row in rng.choice(pool, size=count, replace=False):
                item_id, level, b = bank.item_id[row], bank.level[row], bank.hidden_b[row]
                c = skill_of[row]
                idle = 0.0 if np.isnan(last_day[c]) else day - last_day[c]
                theta = (
                    theta0[c] + params.learning_eta * np.log1p(answered[c]) - params.forgetting_delta * idle
                )
                rapid = rng.random() < focus
                correct = int(rng.random() < (0.25 if rapid else _sigmoid(theta - b)))
                if rng.random() < params.behavior_signal:
                    seconds, changes, skipped, revisits = _behaviour(rng, theta - b, rapid, correct)
                else:
                    seconds, changes, skipped, revisits = _behaviour(rng, 0.0, False, 1)
                truth.append((user, attempt, item_id, t, theta, b, int(rapid), correct))
                emit(user, attempt, item_id, start, "item.difficulty", EPOCH_MS, LEVEL_INDEX[level])
                emit(user, attempt, item_id, start, "question.opened", t)
                # visits: first visit, then one per revisit; changes spread over the visits
                visits = 1 + revisits
                shares = rng.dirichlet(np.ones(visits))
                change_visit = rng.integers(visits, size=changes)
                for v in range(visits):
                    begin = t
                    t += max(1, int(round(seconds * shares[v] * 1000)))
                    if v:
                        emit(user, attempt, item_id, start, "question.revisited", begin + 1)
                    for k in range(int((change_visit == v).sum())):
                        emit(user, attempt, item_id, start, "answer.changed", begin + 2 + k)
                    if v == 0 and skipped:
                        emit(user, attempt, item_id, start, "question.skipped", t - 1)
                    emit(user, attempt, item_id, start, "visit.ended", t, begin)
                emit(user, attempt, item_id, start, "item.correctness", t, correct)
                answered[c] += 1
                last_day[c] = day
                t += 1000  # next item opens one second later
            clock = t

    directory.mkdir(parents=True, exist_ok=True)
    frame = pd.DataFrame(events, columns=list(EVENT_COLUMNS))
    # value: numbers stay numbers; visit.ended carries the visit start (ms)
    frame["value"] = frame["value"].astype("float64")
    frame.to_parquet(directory / "events.parquet", engine="pyarrow", index=False)
    bank.to_parquet(directory / "items.parquet", engine="pyarrow", index=False)
    pd.DataFrame(
        truth, columns=["user_id", "attempt_id", "item_id", "opened_ms", "theta", "b", "rapid", "correct"]
    ).to_parquet(directory / "truth.parquet", engine="pyarrow", index=False)
    manifest = {
        "source": "synthetic",
        "license": "CC0-1.0",
        "generator": GENERATOR_VERSION,
        "use": "pipeline checks only; not scientific results",
        "params": asdict(params),
        "rows": {"events": len(frame), "items": len(bank), "answers": len(truth)},
        "sha256": {
            name: hashlib.sha256((directory / name).read_bytes()).hexdigest()
            for name in ("events.parquet", "items.parquet", "truth.parquet")
        },
        "createdAt": datetime.now(timezone.utc).isoformat(),
    }
    (directory / "manifest.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    return directory / "events.parquet"


def _iso_many(ms: np.ndarray) -> list[str]:
    text = pd.to_datetime(ms, unit="ms", utc=True).strftime("%Y-%m-%dT%H:%M:%S.%f")
    return [value[:-3] + "Z" for value in text]


def observation_items(events: pd.DataFrame) -> list[tuple[str, str, int | None, dict]]:
    """Group observations into behavioral_features v1 inputs: (user_id, item_id, opened_ms, item dict).

    Rows of one (user, attempt, item) must be contiguous, as the generator and export write them.
    """
    keys = list(zip(events.user_id.tolist(), events.attempt_id.tolist(), events.item_id.tolist()))
    kinds = events.kind.tolist()
    ids = events.obs_id.tolist()
    occurred_ms = events.occurred_ms.to_numpy()
    occurred, available = _iso_many(occurred_ms), _iso_many(events.available_ms.to_numpy())
    raw = events.value.to_numpy()
    visit_start = _iso_many(np.nan_to_num(raw, nan=0).astype(np.int64))
    started = _iso_many(events.attempt_started_ms.to_numpy())
    out: list[tuple[str, str, int | None, dict]] = []
    seen: set[tuple] = set()
    begin = 0
    for end in range(1, len(keys) + 1):
        if end < len(keys) and keys[end] == keys[begin]:
            continue
        key = keys[begin]
        if key in seen:
            raise ValueError("Quan sát của một câu trong một lượt làm bài phải nằm liền nhau.")
        seen.add(key)
        observations, opened = [], None
        for r in range(begin, end):
            kind = kinds[r]
            if kind == "visit.ended":
                value = visit_start[r]
            elif kind == "item.correctness":
                value = int(raw[r])
            elif kind == "item.difficulty":
                value = float(raw[r])
            else:
                value = None
                if kind == "question.opened" and opened is None:
                    opened = int(occurred_ms[r])
            observations.append(
                {
                    "id": ids[r],
                    "kind": kind,
                    "occurred_at": occurred[r],
                    "available_at": available[r],
                    "value": value,
                }
            )
        out.append(
            (
                key[0],
                key[2],
                opened,
                {"schema_version": 1, "attempt_started_at": started[begin], "observations": observations},
            )
        )
        begin = end
    return out
