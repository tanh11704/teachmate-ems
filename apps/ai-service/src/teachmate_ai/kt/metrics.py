import numpy as np
from sklearn.metrics import accuracy_score, brier_score_loss, log_loss, roc_auc_score

from .errors import InsufficientDataError


def evaluate(y_true: np.ndarray, y_prob: np.ndarray, partition: str = "đánh giá") -> dict[str, float | int]:
    if not len(y_true):
        raise InsufficientDataError(f"Chưa đủ dữ liệu. Tập {partition} không có target.")
    if set(np.unique(y_true)) != {0, 1}:
        raise InsufficientDataError(f"Tập {partition} chỉ có một loại nhãn. Không thể tính AUC.")
    if y_prob.shape != y_true.shape or not np.isfinite(y_prob).all() or np.any((y_prob < 0) | (y_prob > 1)):
        raise InsufficientDataError(f"Xác suất dự đoán của tập {partition} không hợp lệ.")
    return {
        "auc": float(roc_auc_score(y_true, y_prob)),
        "nll": float(log_loss(y_true, np.clip(y_prob, 1e-7, 1 - 1e-7))),
        "brier": float(brier_score_loss(y_true, y_prob)),
        "accuracy": float(accuracy_score(y_true, y_prob >= 0.5)),
        "n": len(y_true),
    }
