from dataclasses import dataclass
from pathlib import Path
from typing import Protocol

import numpy as np

from ..sequences import StudentSequence, TargetKey


@dataclass(frozen=True)
class FitReport:
    best_epoch: int
    valid_metrics: dict[str, float | int]


@dataclass(frozen=True)
class Predictions:
    keys: tuple[TargetKey, ...]
    probabilities: np.ndarray


class KnowledgeTracingBaseline(Protocol):
    name: str

    def fit(self, train: list[StudentSequence], valid: list[StudentSequence], seed: int) -> FitReport: ...

    def predict(self, sequences: list[StudentSequence]) -> Predictions: ...

    def save(self, directory: Path) -> list[Path]: ...

    def hyperparameters(self) -> dict: ...
