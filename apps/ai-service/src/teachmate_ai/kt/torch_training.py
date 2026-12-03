from abc import ABC, abstractmethod
from collections.abc import Iterator
from copy import deepcopy
from dataclasses import dataclass
from pathlib import Path

import numpy as np
import torch
from torch import nn

from .config import DeepConfig, canonical_json
from .metrics import evaluate
from .models.base import FitReport, Predictions
from .reproducibility import seed_everything
from .sequences import StudentSequence, TargetKey, sliding_windows, target_mask


@dataclass(frozen=True)
class Batch:
    skills: torch.Tensor
    items: torch.Tensor
    correct: torch.Tensor
    mask: torch.Tensor
    keys: list[TargetKey]

    def logits(self, network: nn.Module) -> torch.Tensor:
        logits = network(self.skills[:, :-1], self.correct[:, :-1], self.skills[:, 1:], self.items[:, 1:])
        return logits[self.mask]


Window = tuple[int, slice]


def _batches(sequences: list[StudentSequence], windows: list[Window], batch_size: int) -> Iterator[Batch]:
    for offset in range(0, len(windows), batch_size):
        current = windows[offset : offset + batch_size]
        width = max(window.stop - window.start for _, window in current)
        skills, items, correct = (torch.zeros((len(current), width), dtype=torch.long) for _ in range(3))
        mask = torch.zeros((len(current), width - 1), dtype=torch.bool)
        keys = []
        for row, (student, window) in enumerate(current):
            seq = sequences[student]
            size = window.stop - window.start
            skills[row, :size] = torch.from_numpy(seq.skills[window])
            items[row, :size] = torch.from_numpy(seq.items[window])
            correct[row, :size] = torch.from_numpy(seq.correct[window])
            mask[row, : size - 1] = True
            keys.extend((student, position) for position in range(window.start + 1, window.stop))
        yield Batch(skills, items, correct, mask, keys)


class TorchBaseline(ABC):
    def __init__(self, config: DeepConfig, skill_count: int, item_count: int, max_seq_len: int) -> None:
        self.config = config
        self.skill_count = skill_count
        self.item_count = item_count
        self.max_seq_len = max_seq_len
        self.network: nn.Module

    @abstractmethod
    def build_network(self) -> nn.Module:
        raise NotImplementedError

    def _windows(self, sequences: list[StudentSequence]) -> list[Window]:
        return [
            (student, window)
            for student, sequence in enumerate(sequences)
            for window in sliding_windows(sequence, self.max_seq_len)
        ]

    def fit(self, train: list[StudentSequence], valid: list[StudentSequence], seed: int) -> FitReport:
        seed_everything(seed)
        self.network = self.build_network().cpu()
        optimizer = torch.optim.Adam(self.network.parameters(), lr=self.config.lr)
        loss_function = nn.BCEWithLogitsLoss()
        windows = self._windows(train)
        rng = np.random.default_rng(seed)
        valid_labels = target_mask(valid).labels
        best, best_state = None, None
        for epoch in range(1, self.config.max_epochs + 1):
            rng.shuffle(windows)
            self.network.train()
            for batch in _batches(train, windows, self.config.batch_size):
                optimizer.zero_grad()
                loss = loss_function(batch.logits(self.network), batch.correct[:, 1:][batch.mask].float())
                loss.backward()
                optimizer.step()
            metrics = evaluate(valid_labels, self.predict(valid).probabilities, "valid")
            if best is None or metrics["nll"] < best.valid_metrics["nll"]:
                best = FitReport(epoch, metrics)
                best_state = deepcopy(self.network.state_dict())
            if epoch - best.best_epoch >= self.config.patience:
                break
        self.network.load_state_dict(best_state)
        return best

    @torch.inference_mode()
    def predict(self, sequences: list[StudentSequence]) -> Predictions:
        self.network.eval()
        keys, probabilities = [], []
        for batch in _batches(sequences, self._windows(sequences), self.config.batch_size):
            keys.extend(batch.keys)
            probabilities.append(batch.logits(self.network).sigmoid().numpy())
        return Predictions(tuple(keys), np.concatenate(probabilities) if probabilities else np.empty(0))

    def hyperparameters(self) -> dict:
        return {
            **self.config.model_dump(),
            "skill_count": self.skill_count,
            "item_count": self.item_count,
            "max_seq_len": self.max_seq_len,
        }

    def save(self, directory: Path) -> list[Path]:
        model = directory / "model.pt"
        config = directory / "hyperparameters.json"
        torch.save(self.network.state_dict(), model)
        config.write_bytes(canonical_json(self.hyperparameters()))
        return [model, config]
