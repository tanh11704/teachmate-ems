"""BAKT demo inference. Unit tests use a tiny random network (no Eedi weights needed).
The parity test runs only when TEACHMATE_BAKT_BUNDLE points to a bundle exported by teachmate-research."""

import hashlib
import json
import os
from pathlib import Path

import numpy as np
import pytest
import torch
from fastapi.testclient import TestClient

from teachmate_ai.bakt_demo.app import create_app
from teachmate_ai.bakt_demo.irt import TopicPosterior
from teachmate_ai.bakt_demo.network import BaktNoId
from teachmate_ai.bakt_demo.predictor import Answer, DemoPredictor

LEVELS = {"easy": -1.4, "medium": -0.66, "hard": -0.03}


def tiny_bundle(tmp_path: Path, stacking: dict | None = None) -> Path:
    torch.manual_seed(0)
    net = BaktNoId(n_topics=6, n_feats=4, emb_dim=8, hidden=16)
    torch.save(net.state_dict(), tmp_path / "m.pt")
    bundle = {
        "name": "tiny",
        "use": "test",
        "source": "random",
        "architecture": {
            "model": "bakt-noid",
            "n_items": 1,
            "n_topics": 6,
            "emb_dim": 8,
            "hidden": 16,
            "n_feats": 4,
        },
        "members": [
            {
                "file": "m.pt",
                "seed": 0,
                "sha256": hashlib.sha256((tmp_path / "m.pt").read_bytes()).hexdigest(),
            }
        ],
        "features": {
            "order": ["elapsed_log", "elapsed_missing", "confidence", "confidence_missing"],
            "elapsed_cap_min": 30.0,
        },
        "calibration": {"a": 1.0, "c": 0.0},
        "stacking": stacking,
        "level_b": LEVELS,
        "rho": 0.78,
        "topics": [{"topic_id": k, "name": f"T{k}"} for k in range(1, 7)],
    }
    (tmp_path / "bundle.json").write_text(json.dumps(bundle), encoding="utf-8")
    return tmp_path


def block(topic: int, correct: int, n: int = 8) -> list[Answer]:
    return [Answer(topic, LEVELS["medium"], correct, 1.0) for _ in range(n)]


def test_mastery_separates_topics_and_ignores_order(tmp_path):
    p = DemoPredictor.from_directory(tiny_bundle(tmp_path))
    a = {m["topic_id"]: m["mastery_pct"] for m in p.predict(block(2, 1) + block(5, 0))["mastery"]}
    b = {m["topic_id"]: m["mastery_pct"] for m in p.predict(block(5, 0) + block(2, 1))["mastery"]}
    assert a == b
    assert a[2] > a[1] + 5 and a[5] < a[1] - 5


def test_next_prediction_uses_only_the_past(tmp_path):
    p = DemoPredictor.from_directory(tiny_bundle(tmp_path))
    history = block(3, 1, 4)
    one = p.predict(history, 3, 0.0)["p_next"]
    assert 0 < one < 1 and p.predict(history, 3, 0.0)["p_next_source"] == "bakt"
    assert p.predict([], 3, 0.0)["p_next_source"] == "irt1pl-hier"


def test_rejects_tampered_weights(tmp_path):
    path = tiny_bundle(tmp_path)
    (path / "m.pt").write_bytes((path / "m.pt").read_bytes() + b"x")
    with pytest.raises(RuntimeError):
        DemoPredictor.from_directory(path)


def test_irt_posterior_matches_closed_form_without_answers():
    post = TopicPosterior(6, 0.78).posterior()
    assert np.allclose(post.sum(1), 1) and np.allclose(post[0], post[5])


def test_api(tmp_path):
    predictor = DemoPredictor.from_directory(
        tiny_bundle(tmp_path, {"candidate": "S1", "coef": [1.0, 0.2], "intercept": 0.0})
    )
    with TestClient(create_app(lambda: predictor)) as client:
        body = {
            "history": [{"topicId": 2, "level": "medium", "correct": True, "elapsedMinutes": 1}],
            "next": {"topicId": 2, "level": "hard"},
        }
        res = client.post("/internal/v1/bakt-demo:predict", json=body)
        assert res.status_code == 200
        data = res.json()
        assert data["pNextSource"] == "stack" and len(data["mastery"]) == 6
        assert (
            client.post(
                "/internal/v1/bakt-demo:predict",
                json={"history": [{"topicId": 9, "level": "easy", "correct": True}]},
            ).status_code
            == 422
        )
        assert client.get("/internal/v1/bakt-demo/health").json()["status"] == "ok"
    with TestClient(create_app(lambda: None)) as client:
        assert client.post("/internal/v1/bakt-demo:predict", json={"history": []}).status_code == 503


@pytest.mark.skipif(not os.environ.get("TEACHMATE_BAKT_BUNDLE"), reason="needs a local research bundle")
def test_parity_with_research_bundle():
    directory = Path(os.environ["TEACHMATE_BAKT_BUNDLE"])
    predictor = DemoPredictor.from_directory(directory)
    for case in json.loads((directory / "golden.json").read_text(encoding="utf-8")):
        history = [
            Answer(
                h["topic_id"],
                predictor.difficulty(h.get("b"), h.get("level")),
                int(h["correct"]),
                h.get("elapsed_minutes"),
                h.get("confidence"),
            )
            for h in case["history"]
        ]
        nxt = case["next"]
        got = predictor.predict(
            history, nxt["topic_id"], predictor.difficulty(nxt.get("b"), nxt.get("level"))
        )
        exp = case["expected"]
        for key in ("p_next", "p_next_irt", "p_next_source"):
            if isinstance(exp[key], float):
                assert got[key] == pytest.approx(exp[key], abs=1e-5), (case["name"], key)
            else:
                assert got[key] == exp[key], (case["name"], key)
        assert [m["mastery_pct"] for m in got["mastery"]] == [m["mastery_pct"] for m in exp["mastery"]], case[
            "name"
        ]
        assert got["trajectory"] == exp["trajectory"], case["name"]


# ---------------------------------------------------------------- adaptive practice (CAT)
from teachmate_ai.bakt_demo.cat import mi_own, weak_probability  # noqa: E402
from teachmate_ai.bakt_demo.practice import ItemBank, Response, minutes, next_step  # noqa: E402


def test_item_bank_is_valid():
    bank = ItemBank.load()
    assert len(bank.items) >= 30 and set(bank.topics) == set(range(1, 7))
    for item in bank.items.values():
        assert item["level"] in LEVELS and 0 <= item["answer"] < len(item["options"]) == 4
        assert item["topicId"] in bank.topics


def test_mi_own_prefers_informative_items():
    post = TopicPosterior(6, 0.78).posterior()
    scores = mi_own(post, np.array([0, 0, 0]), np.array([-0.66, 3.5, -3.5]), tau=-0.66)
    assert scores[0] > scores[1] and scores[0] > scores[2] and (scores >= 0).all()
    assert np.allclose(weak_probability(post, -0.66), weak_probability(post, -0.66)[0])


def test_practice_grades_and_never_repeats(tmp_path):
    predictor = DemoPredictor.from_directory(tiny_bundle(tmp_path))
    bank = ItemBank.load()
    first = next_step(predictor, bank, [], max_items=15)
    assert first["next_item"] is not None and "answer" not in first["next_item"]
    item = bank.items[first["next_item"]["id"]]
    right = next_step(predictor, bank, [Response(item["id"], item["answer"], 30.0)], max_items=15)
    assert right["graded"] == [{"itemId": item["id"], "correct": True, "answer": item["answer"]}]
    assert right["next_item"]["id"] != item["id"]
    done = next_step(predictor, bank, [Response(item["id"], 0)], max_items=1)
    assert done["done"] and done["next_item"] is None
    with pytest.raises(ValueError):
        next_step(predictor, bank, [Response(item["id"], 0), Response(item["id"], 1)], max_items=15)


def test_minutes_floor_like_eedi():
    assert minutes(None) is None and minutes(59) == 0 and minutes(60) == 1 and minutes(150) == 2


def test_practice_api(tmp_path):
    predictor = DemoPredictor.from_directory(tiny_bundle(tmp_path))
    with TestClient(create_app(lambda: predictor)) as client:
        res = client.post("/internal/v1/bakt-demo/practice:next", json={"responses": []})
        assert res.status_code == 200 and res.json()["nextItem"]["id"]
        bad = client.post(
            "/internal/v1/bakt-demo/practice:next", json={"responses": [{"itemId": "x", "choice": 0}]}
        )
        assert bad.status_code == 422


from teachmate_ai.bakt_demo.cat_sim import POLICIES, SCENARIOS, quota, simulate  # noqa: E402
from teachmate_ai.bakt_demo.practice import DEFAULT_ITEMS, select_next  # noqa: E402

LEVEL_B = {"easy": -1.4, "medium": -0.66, "hard": -0.03}


def _hidden_b(bank, sd=0.4, seed=0):
    rng = np.random.default_rng(seed)
    return {i: LEVEL_B[it["level"]] + float(rng.normal(0, sd)) for i, it in bank.items.items()}


def test_cat_sim_policies_agree_after_whole_bank():
    bank = ItemBank.load()
    hidden = _hidden_b(bank)
    rows, alloc, keep, weak = simulate(bank, LEVEL_B, 0.78, hidden, hidden, n_students=8, seed=1)
    n = len(bank.items)
    for scenario in SCENARIOS:
        finals = [keep[(scenario, p)][0][:, n, :] for p in POLICIES]
        for q in finals[1:]:
            np.testing.assert_allclose(q, finals[0], atol=1e-10)  # answer order does not change the posterior
        for p in POLICIES:
            asked = keep[(scenario, p)][1]
            assert all(sorted(np.bincount(a, minlength=6)) == [6] * 6 for a in asked)  # every item once
    # calibrated == oracle here (same b), so their curves must be identical
    cal = [r["f1"] for r in rows if r["scenario"] == "calibrated"]
    ora = [r["f1"] for r in rows if r["scenario"] == "oracle"]
    assert cal == ora
    assert {r["L"] for r in rows} == set(range(n + 1))


def test_cat_sim_balanced_cycles_topics_and_quota():
    bank = ItemBank.load()
    hidden = _hidden_b(bank)
    _, _, keep, _ = simulate(bank, LEVEL_B, 0.78, hidden, hidden, n_students=2, seed=3, scenarios=("level",))
    assert list(keep[("level", "Balanced")][1][0][:12]) == list(range(6)) * 2
    assert quota(30, 6) == (3, 8) and quota(15, 6) == (1, 4)  # research defaults (README_cat_engine)


def test_select_next_uses_given_difficulties():
    bank = ItemBank.load()
    post = TopicPosterior(6, 0.78).posterior()
    cands = [it for it in bank.items.values() if it["topicId"] == 1]
    far = [5.0] * len(cands)
    near = list(far)
    near[3] = LEVEL_B["medium"]  # only this item is informative about the weak label
    assert select_next(post, cands, near, LEVEL_B["medium"])[0]["id"] == cands[3]["id"]


def _params(tmp_path, bank, passed=True, sha=None):
    b = _hidden_b(bank, seed=5)
    data = {
        "source": "synthetic",
        "bankSha256": sha or hashlib.sha256(DEFAULT_ITEMS.read_bytes()).hexdigest(),
        "acceptance": {"passed": passed},
        "items": {i: {"b": v} for i, v in b.items()},
    }
    p = tmp_path / "item_params.json"
    p.write_text(json.dumps(data), encoding="utf-8")
    return p, b


def test_calibrated_bank_is_used_and_checked(tmp_path):
    bank = ItemBank.load()
    p, b = _params(tmp_path, bank)
    cal = ItemBank.calibrated(p)
    item = next(iter(cal.items.values()))
    assert cal.b_source == "calibrated-synthetic"
    assert cal.b(item, LEVEL_B) == pytest.approx(b[item["id"]])
    assert cal.public(item, LEVEL_B)["b"] == pytest.approx(b[item["id"]])
    assert bank.b(item, LEVEL_B) == LEVEL_B[item["level"]]  # no file: three level values
    with pytest.raises(ValueError):
        ItemBank.calibrated(_params(tmp_path, bank, passed=False)[0])
    with pytest.raises(ValueError):
        ItemBank.calibrated(_params(tmp_path, bank, sha="0" * 64)[0])
