"""Hierarchical IRT-1PL posterior over topic abilities for ONE student, on a grid.

theta_k = sqrt(rho) g + sqrt(1 - rho) e_k. Given g the theta_k are independent, so the posterior is exact on a
two-level grid (same maths as the research cat_engine.estimation.HierarchicalPosterior):
    M_k(g)        = sum_theta L_k(theta) T(g, theta)        T(g, .) = N(sqrt(rho) g, 1 - rho), normalised
    p(g | D)      ~ phi(g) prod_k M_k(g)
    p(theta_k | D) = sum_g p(g | D) L_k(theta_k) T(g, theta_k) / M_k(g)
"""

import numpy as np

TINY = 1e-300
GRID = np.linspace(-4.0, 4.0, 61)


def _log_sigmoid(z: np.ndarray) -> np.ndarray:
    return -np.logaddexp(0.0, -z)


def _normal_pdf(x, mu, var):
    return np.exp(-0.5 * (x - mu) ** 2 / var) / np.sqrt(2 * np.pi * var)


class TopicPosterior:
    def __init__(self, n_topics: int, rho: float) -> None:
        self.rho = float(np.clip(rho, 1e-6, 1 - 1e-4))
        self.loglik = np.zeros((n_topics, GRID.size))
        transition = _normal_pdf(GRID[None, :], np.sqrt(self.rho) * GRID[:, None], 1.0 - self.rho)
        self.transition = transition / transition.sum(axis=1, keepdims=True)
        prior = _normal_pdf(GRID, 0.0, 1.0)
        self.log_prior = np.log(prior / prior.sum())

    def update(self, topic_index: int, b: float, correct: int) -> None:
        z = GRID - b
        self.loglik[topic_index] += _log_sigmoid(z) if correct else _log_sigmoid(-z)

    def posterior(self) -> np.ndarray:
        """p(theta_k | answers), shape (n_topics, grid), each row sums to 1."""
        likelihood = np.exp(self.loglik - self.loglik.max(axis=1, keepdims=True))
        m = np.maximum(likelihood @ self.transition.T, TINY)
        log_pg = self.log_prior + np.log(m).sum(axis=0)
        pg = np.exp(log_pg - log_pg.max())
        pg /= pg.sum()
        post = likelihood * ((pg[None, :] / m) @ self.transition)
        return post / post.sum(axis=1, keepdims=True)


def p_correct(post_row: np.ndarray, b: float) -> float:
    return float((post_row / (1.0 + np.exp(-(GRID - b)))).sum())
