import hashlib
import math
import os
from dataclasses import dataclass
from decimal import Decimal
from pathlib import Path
from tempfile import NamedTemporaryFile
from typing import Annotated, Literal

import numpy as np
import pandas as pd
from pydantic import Field, ValidationError

from .config import Fraction, Seed, Settings, SplitConfig, canonical_json
from .dataset import Sha256, Snapshot
from .errors import (
    ConfigError,
    DatasetNotFoundError,
    InsufficientDataError,
    SnapshotMismatchError,
    SplitLeakageError,
    TestSetAccessError,
)

PARTITIONS = ("train", "valid", "test")


class SplitManifest(Settings):
    schemaVersion: Literal[1]
    splitId: Sha256
    snapshotSha256: Sha256
    seed: Seed
    fractions: dict[str, Fraction]
    minInteractionsPerStudent: Annotated[int, Field(ge=2)]
    train: list[str]
    valid: list[str]
    test: list[str]
    droppedStudents: Annotated[int, Field(ge=0)]

    def to_bytes(self) -> bytes:
        return canonical_json(self.model_dump()) + b"\n"


class ModelSelection:
    __slots__ = ("_token",)

    def __init__(self) -> None:
        self._token: object | None = None

    def freeze(self) -> object:
        if self._token is not None:
            raise TestSetAccessError("Lựa chọn mô hình đã được chốt.")
        self._token = object()
        return self._token


class SealedTestSet:
    __slots__ = ("__frame", "__selection")

    def __init__(self, frame: pd.DataFrame, selection: ModelSelection) -> None:
        self.__frame: pd.DataFrame | None = frame
        self.__selection = selection

    def open_for_final_evaluation(self, selection_token: object) -> pd.DataFrame:
        if selection_token is None or selection_token is not self.__selection._token or self.__frame is None:
            raise TestSetAccessError("Chỉ mở tập test một lần sau khi chốt lựa chọn mô hình.")
        frame, self.__frame = self.__frame, None
        return frame


@dataclass(frozen=True)
class SplitData:
    train: pd.DataFrame
    valid: pd.DataFrame
    sealed_test: SealedTestSet
    selection: ModelSelection
    manifest: SplitManifest
    content: bytes

    @property
    def sha256(self) -> str:
        return hashlib.sha256(self.content).hexdigest()


def _eligible(snapshot: Snapshot, minimum: int) -> tuple[list[str], int]:
    counts = snapshot.frame.groupby("user_id", sort=True).size()
    kept = counts[counts >= minimum]
    return kept.index.tolist(), len(counts) - len(kept)


def _check_nonempty(partitions: dict[str, list[str]]) -> None:
    for name, students in partitions.items():
        if not students:
            raise InsufficientDataError(f"Chưa đủ dữ liệu. Tập {name} không có học sinh.")


def create_split(snapshot: Snapshot, config: SplitConfig) -> SplitManifest:
    students, dropped = _eligible(snapshot, config.min_interactions_per_student)
    np.random.default_rng(config.seed).shuffle(students)
    # Use the configured decimal proportions to avoid losing a row to float rounding.
    train_end = math.floor(Decimal(str(config.train_fraction)) * len(students))
    valid_end = train_end + math.floor(Decimal(str(config.valid_fraction)) * len(students))
    partitions = {
        "train": students[:train_end],
        "valid": students[train_end:valid_end],
        "test": students[valid_end:],
    }
    _check_nonempty(partitions)
    payload = dict(
        schemaVersion=1,
        snapshotSha256=snapshot.sha256,
        seed=config.seed,
        fractions=config.fractions,
        minInteractionsPerStudent=config.min_interactions_per_student,
        droppedStudents=dropped,
        **partitions,
    )
    manifest = SplitManifest(splitId=hashlib.sha256(canonical_json(payload)).hexdigest(), **payload)
    path = Path(config.path)
    path.parent.mkdir(parents=True, exist_ok=True)
    content = manifest.to_bytes()
    # Publish a complete file without overwriting an existing split, including on concurrent calls.
    with NamedTemporaryFile(dir=path.parent, delete=False) as temporary:
        staged_path = Path(temporary.name)
        temporary.write(content)
    try:
        os.link(staged_path, path)
    except FileExistsError:
        if path.read_bytes() != content:
            raise ConfigError("Tệp split đã có nội dung khác. Hãy dùng đường dẫn mới.")
    finally:
        staged_path.unlink()
    return manifest


def load_split(path: Path, snapshot: Snapshot, config: SplitConfig | None = None) -> SplitData:
    try:
        content = path.read_bytes()
        manifest = SplitManifest.model_validate_json(content)
    except FileNotFoundError:
        raise DatasetNotFoundError("Chưa có tệp split. Hãy tạo split trước khi huấn luyện.") from None
    except (OSError, ValidationError):
        raise ConfigError("Tệp split sai schema v1 hoặc không đọc được.") from None
    if snapshot.sha256 != manifest.snapshotSha256:
        raise SnapshotMismatchError("Split thuộc snapshot có SHA-256 khác.")
    partitions = {name: getattr(manifest, name) for name in PARTITIONS}
    _check_nonempty(partitions)
    students = [student for group in partitions.values() for student in group]
    if len(set(students)) != len(students):
        raise SplitLeakageError("Split chứa học sinh lặp trong hoặc giữa các tập.")
    payload = manifest.model_dump(exclude={"splitId"})
    if hashlib.sha256(canonical_json(payload)).hexdigest() != manifest.splitId:
        raise SnapshotMismatchError("Nội dung split không khớp splitId.")
    if config is not None and (
        manifest.seed != config.seed
        or manifest.fractions != config.fractions
        or manifest.minInteractionsPerStudent != config.min_interactions_per_student
    ):
        raise ConfigError("Cấu hình chia dữ liệu khác manifest split. Hãy tạo split mới.")
    eligible, dropped = _eligible(snapshot, manifest.minInteractionsPerStudent)
    if set(students) != set(eligible) or dropped != manifest.droppedStudents:
        raise SnapshotMismatchError("Danh sách hoặc số lượng học sinh trong split không khớp snapshot.")
    selection = ModelSelection()
    frame = snapshot.frame
    return SplitData(
        train=frame[frame.user_id.isin(manifest.train)],
        valid=frame[frame.user_id.isin(manifest.valid)],
        sealed_test=SealedTestSet(frame[frame.user_id.isin(manifest.test)], selection),
        selection=selection,
        manifest=manifest,
        content=content,
    )
