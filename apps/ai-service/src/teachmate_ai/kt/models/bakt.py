"""BAKT (Behavior-Aware Knowledge Tracing), item-agnostic, on TeachMate features (behavioral_features v1).

Same architecture as the research model bakt-noid (teachmate-research bakt/models.py):

  input at t   concept_emb(skill_t) + Linear(b_t)                       item part (no item id)
               + correct_emb(correct_t)                                  response part
               + Linear(behaviour_t)                                     behaviour part (BAKT only)
               -> concat -> Linear + ReLU -> GRU -> h_t
  head 1       P(correct at t+1) = MLP([h_t, item part of t+1])
  head 2       theta_t = Linear(h_t), one ability per concept; aux P = sigmoid(theta_t[concept_{t+1}] - b_{t+1})
  loss         BCE(head 1) + aux_weight * BCE(head 2)

b comes from difficulty_index (0..1, higher = harder) as logit(index); the target's b is known before it
is answered, never its behaviour. Behaviour of t only enters the history used for t+1 onwards.
"""

from copy import deepcopy
from dataclasses import dataclass
from pathlib import Path

import numpy as np
import torch
from torch import nn

from ..config import BaktConfig, canonical_json
from ..metrics import evaluate
from ..reproducibility import seed_everything
from ..sequences import StudentSequence, TargetKey, sliding_windows, target_mask
from .base import FitReport, Predictions

# columns of StudentSequence.behavior (dataset.BAKT_COLUMNS order)
DIFFICULTY, ELAPSED, CHANGES, SKIPPED, REVISITS = range(5)
ELAPSED_CAP_SECONDS = 600.0
COUNT_CAP = 5.0
BEHAVIOR_INPUTS = 8  # 4 scaled values + 4 masks
FEATURE_SET = (
    "bakt-features-v1 (behavioral_features v1: difficulty_index, elapsed, changes, skipped, revisits)"
)


def difficulty_b(behavior: np.ndarray) -> np.ndarray:
    """IRT-like difficulty from difficulty_index; 0 when the index is missing."""
    index = np.clip(behavior[:, DIFFICULTY], 0.02, 0.98)
    return np.where(behavior[:, 5 + DIFFICULTY] > 0, np.log(index / (1 - index)), 0.0).astype(np.float32)


def behaviour_inputs(behavior: np.ndarray) -> np.ndarray:
    values = np.stack(
        [
            np.log1p(np.minimum(behavior[:, ELAPSED], ELAPSED_CAP_SECONDS)) / np.log1p(ELAPSED_CAP_SECONDS),
            np.minimum(behavior[:, CHANGES], COUNT_CAP) / COUNT_CAP,
            behavior[:, SKIPPED],
            np.minimum(behavior[:, REVISITS], COUNT_CAP) / COUNT_CAP,
        ],
        axis=1,
    )
    masks = behavior[:, 5 + ELAPSED : 5 + REVISITS + 1]
    return np.concatenate([values * masks, masks], axis=1).astype(np.float32)


class BaktNetwork(nn.Module):
    def __init__(self, skills: int, config: BaktConfig, use_behavior: bool) -> None:
        super().__init__()
        d = config.embed_dim
        self.use_behavior = use_behavior
        self.concept = nn.Embedding(skills, d)
        self.b_proj = nn.Linear(1, d)
        self.correct = nn.Embedding(2, d)
        if use_behavior:
            self.behaviour = nn.Linear(BEHAVIOR_INPUTS, d)
        parts = 3 if use_behavior else 2
        self.fusion = nn.Sequential(nn.Linear(parts * d, d), nn.ReLU(), nn.Dropout(config.dropout))
        self.rnn = nn.GRU(d, config.hidden_size, batch_first=True)
        self.dropout = nn.Dropout(config.dropout)
        self.head1 = nn.Sequential(
            nn.Linear(config.hidden_size + d, config.hidden_size),
            nn.ReLU(),
            nn.Dropout(config.dropout),
            nn.Linear(config.hidden_size, 1),
        )
        self.head2 = nn.Linear(config.hidden_size, skills)

    def item_part(self, skill: torch.Tensor, b: torch.Tensor) -> torch.Tensor:
        return self.concept(skill) + self.b_proj(b.unsqueeze(-1))

    def encode(self, skill, b, correct, behaviour) -> torch.Tensor:
        parts = [self.item_part(skill, b), self.correct(correct)]
        if self.use_behavior:
            parts.append(self.behaviour(behaviour))
        states, _ = self.rnn(self.fusion(torch.cat(parts, dim=-1)))
        return states

    def forward(self, batch: "BaktBatch") -> tuple[torch.Tensor, torch.Tensor]:
        h = self.dropout(
            self.encode(batch.skills[:, :-1], batch.b[:, :-1], batch.correct[:, :-1], batch.behaviour[:, :-1])
        )
        nxt_skill, nxt_b = batch.skills[:, 1:], batch.b[:, 1:]
        logit1 = self.head1(torch.cat([h, self.item_part(nxt_skill, nxt_b)], dim=-1)).squeeze(-1)
        theta = self.head2(h)
        logit2 = theta.gather(-1, nxt_skill.unsqueeze(-1)).squeeze(-1) - nxt_b
        return logit1, logit2


@dataclass(frozen=True)
class BaktBatch:
    skills: torch.Tensor
    b: torch.Tensor
    correct: torch.Tensor
    behaviour: torch.Tensor
    mask: torch.Tensor
    keys: list[TargetKey]


def _batches(sequences, windows, batch_size, cache):
    for offset in range(0, len(windows), batch_size):
        current = windows[offset : offset + batch_size]
        width = max(window.stop - window.start for _, window in current)
        rows = len(current)
        skills = torch.zeros((rows, width), dtype=torch.long)
        correct = torch.zeros((rows, width), dtype=torch.long)
        b = torch.zeros((rows, width))
        behaviour = torch.zeros((rows, width, BEHAVIOR_INPUTS))
        mask = torch.zeros((rows, width - 1), dtype=torch.bool)
        keys = []
        for row, (student, window) in enumerate(current):
            seq = sequences[student]
            size = window.stop - window.start
            b_all, beh_all = cache[student]
            skills[row, :size] = torch.from_numpy(seq.skills[window])
            correct[row, :size] = torch.from_numpy(seq.correct[window])
            b[row, :size] = torch.from_numpy(b_all[window])
            behaviour[row, :size] = torch.from_numpy(beh_all[window])
            mask[row, : size - 1] = True
            keys.extend((student, position) for position in range(window.start + 1, window.stop))
        yield BaktBatch(skills, b, correct, behaviour, mask, keys)


class Bakt:
    """BAKT (use_behavior=True) or its no-behaviour ablation; same training contract as TorchBaseline."""

    def __init__(self, config: BaktConfig, skill_count: int, max_seq_len: int, use_behavior: bool) -> None:
        self.config = config
        self.skill_count = skill_count
        self.max_seq_len = max_seq_len
        self.use_behavior = use_behavior
        self.name = "bakt" if use_behavior else "bakt-nobeh"
        self.network: BaktNetwork

    @staticmethod
    def _cache(sequences: list[StudentSequence]) -> list[tuple[np.ndarray, np.ndarray]]:
        if any(seq.behavior is None for seq in sequences):
            raise ValueError("BAKT cần snapshot có cột hành vi (bakt-prepare).")
        return [(difficulty_b(seq.behavior), behaviour_inputs(seq.behavior)) for seq in sequences]

    def _windows(self, sequences):
        return [
            (student, window)
            for student, sequence in enumerate(sequences)
            for window in sliding_windows(sequence, self.max_seq_len)
        ]

    def fit(self, train: list[StudentSequence], valid: list[StudentSequence], seed: int) -> FitReport:
        seed_everything(seed)
        self.network = BaktNetwork(self.skill_count, self.config, self.use_behavior).cpu()
        optimizer = torch.optim.Adam(self.network.parameters(), lr=self.config.lr)
        loss_function = nn.BCEWithLogitsLoss()
        cache = self._cache(train)
        windows = self._windows(train)
        rng = np.random.default_rng(seed)
        valid_labels = target_mask(valid).labels
        best, best_state = None, None
        for epoch in range(1, self.config.max_epochs + 1):
            rng.shuffle(windows)
            self.network.train()
            for batch in _batches(train, windows, self.config.batch_size, cache):
                optimizer.zero_grad()
                logit1, logit2 = self.network(batch)
                labels = batch.correct[:, 1:][batch.mask].float()
                loss = loss_function(logit1[batch.mask], labels) + self.config.aux_weight * loss_function(
                    logit2[batch.mask], labels
                )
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
        cache = self._cache(sequences)
        keys, probabilities = [], []
        for batch in _batches(sequences, self._windows(sequences), self.config.batch_size, cache):
            keys.extend(batch.keys)
            probabilities.append(self.network(batch)[0][batch.mask].sigmoid().numpy())
        return Predictions(tuple(keys), np.concatenate(probabilities) if probabilities else np.empty(0))

    @torch.inference_mode()
    def concept_ability(self, sequence: StudentSequence) -> np.ndarray:
        """Head 2 ability per concept after each answer: (n, skill_count)."""
        self.network.eval()
        b, behaviour = self._cache([sequence])[0]
        states = self.network.encode(
            torch.from_numpy(sequence.skills)[None],
            torch.from_numpy(b)[None],
            torch.from_numpy(sequence.correct)[None],
            torch.from_numpy(behaviour)[None],
        )
        return self.network.head2(states)[0].numpy()

    def hyperparameters(self) -> dict:
        return {
            **self.config.model_dump(),
            "use_behavior": self.use_behavior,
            "skill_count": self.skill_count,
            "max_seq_len": self.max_seq_len,
            "feature_set": FEATURE_SET,
        }

    def save(self, directory: Path) -> list[Path]:
        model = directory / "model.pt"
        config = directory / "hyperparameters.json"
        torch.save(self.network.state_dict(), model)
        config.write_bytes(canonical_json(self.hyperparameters()))
        return [model, config]
