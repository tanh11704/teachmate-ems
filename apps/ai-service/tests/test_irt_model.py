from pathlib import Path

import numpy as np
import pytest

from teachmate_ai.irt.config import load_config
from teachmate_ai.irt.model import bootstrap, fit
from teachmate_ai.irt.responses import ResponseData

SMOKE_CONFIG = Path(__file__).resolve().parents[1] / "configs/irt/synthetic-smoke.yaml"
DIFFICULTIES = np.linspace(-1.2, 1.2, 7)


def simulated_data(slopes, students=8000):
    rng = np.random.default_rng(174)
    theta = rng.standard_normal((students, 1))
    probability = 1 / (1 + np.exp(-slopes * (theta - DIFFICULTIES)))
    correct = rng.random(probability.shape) < probability
    return ResponseData(
        np.repeat(np.arange(students), len(slopes)),
        np.tile(np.arange(len(slopes)), students),
        correct.ravel(),
        tuple((f"item-{i}", 1) for i in range(len(slopes))),
        students,
    )


@pytest.mark.parametrize("free_slopes", [False, True])
def test_recover_simulated_parameters_and_nested_likelihood(free_slopes):
    slopes = np.array([0.6, 1.7, 1.1, 2.2, 1.5, 0.8, 2.0]) if free_slopes else np.full(7, 1.3)
    data = simulated_data(slopes)
    config = load_config(SMOKE_CONFIG)
    fixed = np.zeros(7, dtype=bool)
    one = fit(data, fixed, config)
    result = fit(data, ~fixed, config, start=one) if free_slopes else one

    assert one.converged and result.converged
    assert result.log_likelihood >= one.log_likelihood - 1e-6
    assert np.all(np.diff(result.b) > 0)
    # Allow finite-sample variation, especially on the least discriminating item.
    np.testing.assert_allclose(result.b, DIFFICULTIES, atol=0.25, rtol=0)
    np.testing.assert_allclose(result.a, slopes, atol=0.35, rtol=0)


def test_one_iteration_does_not_claim_convergence():
    config = load_config(SMOKE_CONFIG)
    config = config.model_copy(
        update={"estimation": config.estimation.model_copy(update={"max_iterations": 1})}
    )
    result = fit(simulated_data(np.full(7, 1.3), 120), np.zeros(7, dtype=bool), config)
    assert not result.converged
    assert result.iterations == 1


def test_single_item_does_not_identify_discrimination():
    config = load_config(SMOKE_CONFIG)
    data = simulated_data(np.full(7, 1.3), 120).subset(np.array([0]))
    result = fit(data, np.zeros(1, dtype=bool), config)
    assert not result.converged


def test_point_fit_and_student_bootstrap_are_reproducible():
    config = load_config(SMOKE_CONFIG)
    config = config.model_copy(
        update={"estimation": config.estimation.model_copy(update={"bootstrap_replicates": 3})}
    )
    data = simulated_data(np.full(7, 1.3), 220)
    fixed = np.zeros(7, dtype=bool)
    first, second = fit(data, fixed, config), fit(data, fixed, config)
    assert first.converged and second.converged
    assert first.log_likelihood == second.log_likelihood
    for name in ("a", "b", "d", "rmsd"):
        np.testing.assert_array_equal(getattr(first, name), getattr(second, name))

    seed = np.random.SeedSequence(7)
    first_sample, second_sample = (bootstrap(data, fixed, config, seed, start) for start in (first, second))
    assert np.all(first_sample.converged_fraction == 1)
    assert np.all(first_sample.sd > 0)
    for name in ("sd", "lower", "upper", "converged_fraction"):
        np.testing.assert_array_equal(getattr(first_sample, name), getattr(second_sample, name))
