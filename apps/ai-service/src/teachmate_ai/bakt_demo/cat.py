"""Next-item selection for the demo: MI-own, as in the research cat_engine.strategy_mi.MIOwnTopic.

Weak label of topic k: Z_k = 1[theta_k < tau]. Score of item i in topic k = I(Y_i; Z_k), computed from the
topic posterior p(theta_k | answers): pick the unanswered item whose answer tells most about whether the
student is weak in that topic. tau = b of a 'medium' item (weak = under 50% on a typical item).
"""

import numpy as np

from .irt import GRID


def _entropy(p: np.ndarray) -> np.ndarray:
    p = np.clip(p, 1e-12, 1 - 1e-12)
    return -(p * np.log(p) + (1 - p) * np.log1p(-p))


def weak_weight(tau: float) -> np.ndarray:
    w = (GRID < tau).astype(float)
    w[np.isclose(GRID, tau)] = 0.5
    return w


def mi_own(post: np.ndarray, topic_index: np.ndarray, b: np.ndarray, tau: float) -> np.ndarray:
    """post: (K, G) topic posterior; topic_index, b: (J,) for candidate items. Returns I(Y_i; Z_k(i)) (J,)."""
    w1 = weak_weight(tau)
    p_item = 1.0 / (1.0 + np.exp(-(GRID[None, :] - b[:, None])))  # (J, G)
    pk = post[topic_index]  # (J, G)
    p1_strong = (pk * (1 - w1) * p_item).sum(1)  # P(Y=1, Z=0)
    p1_weak = (pk * w1 * p_item).sum(1)  # P(Y=1, Z=1)
    pz_weak = (pk * w1).sum(1)
    pz_strong = 1.0 - pz_weak
    cond = pz_strong * _entropy(p1_strong / np.maximum(pz_strong, 1e-300)) + pz_weak * _entropy(
        p1_weak / np.maximum(pz_weak, 1e-300)
    )
    return np.maximum(_entropy(p1_strong + p1_weak) - cond, 0.0)


def weak_probability(post: np.ndarray, tau: float) -> np.ndarray:
    """q_k = P(theta_k < tau | answers) for each topic."""
    return (post * weak_weight(tau)[None, :]).sum(1)
