import hashlib
from dataclasses import dataclass

import numpy as np
import pandas as pd

from .dataset import BAKT_COLUMNS

UNK = 0
TargetKey = tuple[int, int]


def _encode_id(value: str) -> str:
    return hashlib.sha256(value.encode("utf-8")).hexdigest()


@dataclass(frozen=True)
class Vocabulary:
    skills: dict[str, int]
    items: dict[str, int]

    @classmethod
    def from_train(cls, train: pd.DataFrame) -> "Vocabulary":
        return cls(
            {_encode_id(value): index for index, value in enumerate(sorted(train.skill_id.unique()), 1)},
            {_encode_id(value): index for index, value in enumerate(sorted(train.item_id.unique()), 1)},
        )


@dataclass(frozen=True)
class StudentSequence:
    skills: np.ndarray
    items: np.ndarray
    correct: np.ndarray
    # (n, 10) BAKT columns in dataset.BAKT_COLUMNS order, when the snapshot has them.
    behavior: np.ndarray | None = None

    def __len__(self) -> int:
        return len(self.correct)


@dataclass(frozen=True)
class EncodedSequences:
    students: list[StudentSequence]
    unknown_skills: int
    unknown_items: int


def build_sequences(frame: pd.DataFrame, vocabulary: Vocabulary) -> EncodedSequences:
    encoded = frame.assign(
        skill_index=frame.skill_id.map(lambda value: vocabulary.skills.get(_encode_id(value), UNK)),
        item_index=frame.item_id.map(lambda value: vocabulary.items.get(_encode_id(value), UNK)),
    )
    behavior_columns = list(BAKT_COLUMNS) if set(BAKT_COLUMNS) <= set(frame.columns) else None
    students = [
        StudentSequence(
            rows.skill_index.to_numpy(dtype=np.int64, copy=True),
            rows.item_index.to_numpy(dtype=np.int64, copy=True),
            rows.correct.to_numpy(dtype=np.int64, copy=True),
            None if behavior_columns is None else rows[behavior_columns].to_numpy(dtype=np.float32),
        )
        for _, rows in encoded.groupby("user_id", sort=True)
    ]
    return EncodedSequences(
        students, int((encoded.skill_index == UNK).sum()), int((encoded.item_index == UNK).sum())
    )


@dataclass(frozen=True)
class Targets:
    keys: tuple[TargetKey, ...]
    labels: np.ndarray


def target_mask(sequences: list[StudentSequence]) -> Targets:
    keys = tuple(
        (student, position)
        for student, sequence in enumerate(sequences)
        for position in range(1, len(sequence))
    )
    labels = np.concatenate([sequence.correct[1:] for sequence in sequences]) if sequences else np.empty(0)
    return Targets(keys, labels)


def sliding_windows(sequence: StudentSequence, max_seq_len: int) -> list[slice]:
    return [
        slice(start, min(start + max_seq_len, len(sequence)))
        for start in range(0, len(sequence) - 1, max_seq_len - 1)
    ]
