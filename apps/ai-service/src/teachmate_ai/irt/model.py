from dataclasses import dataclass

import numpy as np
from numpy.typing import NDArray

from .config import EstimationConfig, IrtConfig
from .responses import ResponseData

Floats = NDArray[np.float64]
Mask = NDArray[np.bool_]


@dataclass(frozen=True)
class Fit:
    a: Floats
    d: Floats
    b: Floats
    converged: bool
    iterations: int
    log_likelihood: float
    rmsd: Floats


@dataclass(frozen=True)
class Uncertainty:
    sd: Floats
    lower: Floats
    upper: Floats
    converged_fraction: Floats


def _logits(theta: Floats, a: Floats, d: Floats) -> Floats:
    return a * theta[:, None] + d


def _expectation(
    data: ResponseData, weights: Floats, log_prior: Floats, logits: Floats
) -> tuple[float, Floats, Floats]:
    log_joint = np.empty((len(log_prior), data.user_count))
    outcomes = np.where(data.correct, 1, -1)
    for node, row in enumerate(logits):
        log_response = -np.logaddexp(0, -outcomes * row[data.item_idx])
        log_joint[node] = log_prior[node] + np.bincount(data.user_idx, log_response, data.user_count)
    maxima = log_joint.max(axis=0)
    posterior = np.exp(log_joint - maxima)
    normalizers = posterior.sum(axis=0)
    likelihood = float(weights @ (maxima + np.log(normalizers)))
    posterior *= weights / normalizers

    totals = np.empty_like(logits)
    successes = np.empty_like(logits)
    for node, student_mass in enumerate(posterior):
        row_mass = student_mass[data.user_idx]
        totals[node] = np.bincount(data.item_idx, row_mass, len(data.items))
        successes[node] = np.bincount(data.item_idx, row_mass * data.correct, len(data.items))
    return likelihood, totals, successes


def _probabilities(logits: Floats) -> Floats:
    return np.exp(-np.logaddexp(0, -logits))


def _newton_direction(
    theta: Floats, logits: Floats, totals: Floats, successes: Floats, free: Mask
) -> tuple[Floats, Floats] | None:
    probability = _probabilities(logits)
    failure_probability = _probabilities(-logits)
    residual = successes * failure_probability - (totals - successes) * probability
    curvature = totals * probability * failure_probability
    g_a, g_d = theta @ residual, residual.sum(axis=0)
    h_aa, h_ad, h_dd = theta**2 @ curvature, theta @ curvature, curvature.sum(axis=0)
    if not np.all(h_dd > 0):
        return None
    off_diagonal = h_ad / h_dd
    schur = h_aa - h_ad * off_diagonal
    reduced_gradient = g_a - off_diagonal * g_d
    if not np.all(schur > 0):
        return None

    delta_a = np.empty_like(g_a)
    # Each free item solves its own 2x2 system. Shared slopes use the summed Schur complement.
    delta_a[free] = reduced_gradient[free] / schur[free]
    if (~free).any():
        delta_a[~free] = reduced_gradient[~free].sum() / schur[~free].sum()
    delta_d = (g_d - h_ad * delta_a) / h_dd
    if not (np.isfinite(delta_a).all() and np.isfinite(delta_d).all()):
        return None
    return delta_a, delta_d


def _objective(logits: Floats, totals: Floats, successes: Floats) -> float:
    return float(
        -np.sum(successes * np.logaddexp(0, -logits) + (totals - successes) * np.logaddexp(0, logits))
    )


def _maximize(
    theta: Floats,
    a: Floats,
    d: Floats,
    totals: Floats,
    successes: Floats,
    free: Mask,
    config: EstimationConfig,
) -> tuple[Floats, Floats] | None:
    for _ in range(config.max_iterations):
        logits = _logits(theta, a, d)
        current = _objective(logits, totals, successes)
        direction = _newton_direction(theta, logits, totals, successes, free)
        if direction is None or not np.isfinite(current):
            return None
        delta_a, delta_d = direction
        # Allow roundoff in an otherwise monotone step near the optimum.
        slack = 8 * np.finfo(float).eps * max(1, abs(current))
        for attempt in range(32):
            step = 2.0**-attempt
            next_a, next_d = a + step * delta_a, d + step * delta_d
            trial = _objective(_logits(theta, next_a, next_d), totals, successes)
            if np.isfinite(trial) and trial >= current - slack:
                break
        else:
            return None
        change = max(np.abs(next_a - a).max(), np.abs(next_d - d).max())
        a, d = next_a, next_d
        if change <= config.tolerance:
            return a, d
    return None


def fit(
    responses: ResponseData,
    free: Mask,
    config: IrtConfig,
    user_weights: Floats | None = None,
    start: Fit | None = None,
) -> Fit:
    theta = np.linspace(-6, 6, config.estimation.quadrature_points)
    log_prior = -(theta**2) / 2
    log_prior -= np.log(np.exp(log_prior).sum())
    weights = np.ones(responses.user_count) if user_weights is None else user_weights
    sample = np.bincount(responses.item_idx, weights[responses.user_idx], len(responses.items))
    active = sample > 0
    if start is None:
        correct = np.bincount(
            responses.item_idx, weights[responses.user_idx] * responses.correct, len(responses.items)
        )
        a = np.ones(len(responses.items))
        d = np.log(correct + config.prior.pseudo_correct) - np.log(
            sample - correct + config.prior.pseudo_incorrect
        )
    else:
        a, d = start.a.copy(), start.d.copy()

    converged, iterations = False, 0
    answered = np.bincount(responses.user_idx, minlength=responses.user_count)
    # Single-item marginals cannot identify a common discrimination via response correlations.
    identified = ((answered > 1) & (weights > 0)).any()
    with np.errstate(divide="ignore", invalid="ignore", over="ignore", under="ignore"):
        likelihood, totals, successes = _expectation(responses, weights, log_prior, _logits(theta, a, d))
        if identified:
            for iterations in range(1, config.estimation.max_iterations + 1):
                if not np.isfinite(likelihood):
                    break
                updated = _maximize(
                    theta,
                    a[active],
                    d[active],
                    totals[:, active],
                    successes[:, active],
                    free[active],
                    config.estimation,
                )
                if updated is None:
                    break
                next_a, next_d = updated
                change = max(np.abs(next_a - a[active]).max(), np.abs(next_d - d[active]).max())
                a[active], d[active] = next_a, next_d
                likelihood, totals, successes = _expectation(
                    responses, weights, log_prior, _logits(theta, a, d)
                )
                if change <= config.estimation.tolerance and np.isfinite(likelihood):
                    converged = True
                    break
        b = -d / a
        gap = successes - totals * _probabilities(_logits(theta, a, d))
        squared = np.divide(gap**2, totals, out=np.zeros_like(gap), where=totals > 0)
        rmsd = np.sqrt(squared.sum(axis=0) / sample)
    return Fit(a, d, b, converged, iterations, likelihood, rmsd)


def bootstrap(
    responses: ResponseData, free: Mask, config: IrtConfig, seed: np.random.SeedSequence, start: Fit
) -> Uncertainty:
    rng = np.random.default_rng(seed)
    replicates = config.estimation.bootstrap_replicates
    samples = np.full((replicates, len(responses.items), 2), np.nan)
    probabilities = np.full(responses.user_count, 1 / responses.user_count)
    for replicate in range(replicates):
        weights = rng.multinomial(responses.user_count, probabilities).astype(float)
        result = fit(responses, free, config, user_weights=weights, start=start)
        if result.converged:
            covered = np.bincount(responses.item_idx, weights[responses.user_idx], len(responses.items)) > 0
            valid = covered & np.isfinite(result.a) & np.isfinite(result.b)
            samples[replicate, valid] = np.column_stack((result.b[valid], result.a[valid]))

    valid = np.isfinite(samples[:, :, 0])
    sd, lower, upper = np.full((3, len(responses.items), 2), np.nan)
    for item, mask in enumerate(valid.T):
        if mask.sum() >= 2:
            values = samples[mask, item]
            sd[item] = values.std(axis=0, ddof=1)
            lower[item], upper[item] = np.percentile(values, [2.5, 97.5], axis=0)
    return Uncertainty(sd, lower, upper, valid.mean(axis=0))
