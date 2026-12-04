import numpy as np
import pytest
from sklearn.metrics import brier_score_loss, log_loss, roc_auc_score

from teachmate_ai.kt.errors import InsufficientDataError
from teachmate_ai.kt.metrics import evaluate


def test_metrics_match_sklearn():
    labels = np.array([0, 1, 1, 0])
    predicted = np.array([0.0, 0.6, 1.0, 0.7])
    actual = evaluate(labels, predicted)
    assert actual == {
        "auc": roc_auc_score(labels, predicted),
        "nll": log_loss(labels, predicted.clip(1e-7, 1 - 1e-7)),
        "brier": brier_score_loss(labels, predicted),
        "accuracy": 0.75,
        "n": 4,
    }


@pytest.mark.parametrize(
    ("labels", "predicted"),
    [([], []), ([0, 0], [0.1, 0.9]), ([0, 1], [float("nan"), 0.1]), ([0, 1], [0.1, 1.1])],
)
def test_metrics_reject_empty_single_class_and_bad_predictions(labels, predicted):
    with pytest.raises(InsufficientDataError, match="test"):
        evaluate(np.asarray(labels), np.asarray(predicted), "test")
