from dataclasses import replace
from pathlib import Path

import numpy as np
import pytest

from teachmate_ai.irt import stages
from teachmate_ai.irt.config import IrtConfig, load_config
from teachmate_ai.irt.model import Fit, Uncertainty
from teachmate_ai.irt.responses import ResponseData, load_responses
from teachmate_ai.irt.stages import Stage, calibrate
from teachmate_ai.irt.synthetic import generate_synthetic
from teachmate_ai.kt.dataset import manifest_path_for

SMOKE_CONFIG = Path(__file__).resolve().parents[1] / "configs/irt/synthetic-smoke.yaml"


def test_smoke_fixture_reaches_four_stages(tmp_path):
    config = load_config(SMOKE_CONFIG)
    path = generate_synthetic(tmp_path, students=400, seed=7)
    report = calibrate(load_responses(path, manifest_path_for(path)).data, config)

    assert set(item.stage for item in report.items) == set(Stage)
    assert [item.question_version for item in report.items if item.question_id == "item-11"] == [1, 2]
    assert report.models[Stage.TWO_PL]["bic"] < report.models[Stage.ONE_PL]["bic"]
    for item in report.items:
        if item.stage in (Stage.ONE_PL, Stage.TWO_PL):
            assert item.converged and item.discrimination > 0
            assert set(item.standard_errors) == {"difficulty", "discrimination"}
        else:
            assert item.discrimination is None


@pytest.fixture
def small_config():
    settings = load_config(SMOKE_CONFIG).model_dump()
    gates = settings["gates"]
    gates["simple_stats"]["min_responses"] = 2
    gates["one_pl"].update(min_responses=4, min_correct=1, min_incorrect=1)
    gates["two_pl"].update(min_responses=4, min_correct=1, min_incorrect=1, min_bic_improvement=1.0)
    return IrtConfig.model_validate(settings)


@pytest.fixture
def response_data():
    groups = [
        (("a", 1), [0, 1, 2, 3, 4, 5], [0, 1, 0, 1, 0, 1]),
        (("a", 2), [0, 1, 2, 3, 4, 5], [1, 1, 0, 1, 0, 1]),
        (("all-correct", 1), [0, 1, 2, 3], [1, 1, 1, 1]),
        (("disconnected", 1), [6, 7, 8, 9], [0, 0, 1, 1]),
        (("low", 1), [0], [1]),
    ]
    return ResponseData(
        np.array([u for _, users, _ in groups for u in users], dtype=np.intp),
        np.array([i for i, (_, users, _) in enumerate(groups) for _ in users], dtype=np.intp),
        np.array([r for _, _, responses in groups for r in responses], dtype=bool),
        tuple(key for key, _, _ in groups),
        10,
    )


@pytest.fixture
def fits():
    one = Fit(np.ones(2), np.array([-0.4, 0.2]), np.array([0.4, -0.2]), True, 3, -20.0, np.full(2, 0.02))
    two = Fit(np.array([2.0, 1.5]), np.array([-1.4, 0.3]), np.array([0.7, -0.2]), True, 3, -15.0, one.rmsd)
    intervals = Uncertainty(np.full((2, 2), 0.1), np.full((2, 2), -0.5), np.full((2, 2), 2.5), np.ones(2))
    return one, two, intervals


def test_eligibility_and_one_pl_nonconvergence(response_data, small_config, fits, monkeypatch):
    one, _, _ = fits
    monkeypatch.setattr(stages, "fit", lambda *args: replace(one, converged=False))
    items = calibrate(response_data, small_config).items

    assert [(item.stage, item.reasons) for item in items] == [
        (Stage.SIMPLE_STATS, ["NOT_CONVERGED"]),
        (Stage.SIMPLE_STATS, ["NOT_CONVERGED"]),
        (Stage.SIMPLE_STATS, ["NO_RESPONSE_VARIANCE"]),
        (Stage.SIMPLE_STATS, ["DISCONNECTED"]),
        (Stage.PRIOR, ["LOW_SAMPLE"]),
    ]
    assert items[0].difficulty == 0.0 and items[0].discrimination is None
    assert items[-1].difficulty == small_config.prior.difficulty and items[-1].interval95 is None
    assert all(item.payload()["irtGateStatus"] == "FAILED" for item in items)
    assert items[0].payload()["stageGates"] == {
        "SIMPLE_STATS": {"status": "PASSED", "reasons": ["CRITERIA_MET"], "observed": None},
        "ONE_PL": {"status": "FAILED", "reasons": ["NOT_CONVERGED"], "observed": None},
    }
    assert Stage.ONE_PL not in items[-1].stage_gates


@pytest.mark.parametrize(
    "failure, reason",
    [
        ("convergence", "NOT_CONVERGED"),
        ("bic", "NO_BIC_IMPROVEMENT"),
        ("rmsd", "POOR_FIT"),
        ("sd", "UNSTABLE_DISCRIMINATION"),
        ("difficulty_sd", "UNSTABLE_DIFFICULTY"),
        ("range", "PARAMETER_OUT_OF_RANGE"),
        ("bootstrap", "NOT_CONVERGED"),
    ],
)
def test_two_pl_refusal_keeps_exact_one_pl_result(
    failure, reason, response_data, small_config, fits, monkeypatch
):
    one, two, intervals = fits
    broken_two = {
        "convergence": replace(two, converged=False),
        "bic": replace(two, log_likelihood=one.log_likelihood),
        "rmsd": replace(two, rmsd=np.full(2, 0.9)),
        "range": replace(two, a=np.full(2, 9.0)),
    }.get(failure, two)
    bootstrap_sd = {
        "sd": np.array([[0.1, 3.0]] * 2),
        "difficulty_sd": np.array([[3.0, 0.1]] * 2),
    }.get(failure, intervals.sd)
    broken_intervals = replace(
        intervals,
        sd=bootstrap_sd,
        converged_fraction=np.full(2, 0.5) if failure == "bootstrap" else np.ones(2),
    )
    datasets = []

    def point(data, free, config, start=None):
        datasets.append(data)
        return broken_two if free.any() else one

    monkeypatch.setattr(stages, "fit", point)
    monkeypatch.setattr(
        stages, "bootstrap", lambda data, free, *args: broken_intervals if free.any() else intervals
    )
    result = calibrate(response_data, small_config)
    assert len(datasets) == 2 and datasets[0] is datasets[1]
    assert datasets[0].items == (("a", 1), ("a", 2))

    blocked = small_config.model_dump()
    blocked["gates"]["two_pl"]["min_responses"] = 7
    baseline = calibrate(response_data, IrtConfig.model_validate(blocked))
    for actual, retained in zip(result.items[:2], baseline.items[:2], strict=True):
        assert actual.stage == Stage.ONE_PL
        assert actual.reasons == [reason]
        assert actual.payload()["irtGateStatus"] == "PASSED"
        assert actual.stage_gates[Stage.ONE_PL] == retained.stage_gates[Stage.ONE_PL]
        assert actual.stage_gates[Stage.TWO_PL].payload()["reasons"] == [reason]
        assert replace(actual, reasons=retained.reasons, stage_gates=retained.stage_gates) == retained


def test_rejected_fit_observations_are_safe_and_keep_all_reasons(
    response_data, small_config, fits, monkeypatch
):
    one, _, intervals = fits
    monkeypatch.setattr(stages, "fit", lambda *args: replace(one, b=np.array([np.inf, 0.0]), rmsd=np.ones(2)))
    monkeypatch.setattr(
        stages, "bootstrap", lambda *args: replace(intervals, converged_fraction=np.array([np.nan, 1.0]))
    )
    report = calibrate(response_data, small_config)

    item = report.items[0]
    assert item.stage == Stage.SIMPLE_STATS
    gate = item.payload()["stageGates"]["ONE_PL"]
    assert gate["reasons"] == ["NOT_CONVERGED", "PARAMETER_OUT_OF_RANGE", "POOR_FIT"]
    assert gate["observed"] == {
        "difficulty": None,
        "discrimination": 1.0,
        "difficultySd": 0.1,
        "discriminationSd": 0.1,
        "rmsd": 1.0,
        "bootstrapConvergedFraction": None,
    }
