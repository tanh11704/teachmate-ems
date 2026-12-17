from dataclasses import dataclass
from numbers import Integral
from pathlib import Path

import numpy as np
import pandas as pd
from numpy.typing import NDArray

from ..kt.dataset import Snapshot, Source, file_sha256, load_snapshot
from ..kt.errors import DatasetSchemaError, SnapshotMismatchError

VERSION = "question_version"
Item = tuple[str, int]


@dataclass(frozen=True)
class ResponseData:
    user_idx: NDArray[np.intp]
    item_idx: NDArray[np.intp]
    correct: NDArray[np.bool_]
    items: tuple[Item, ...]
    user_count: int

    @property
    def sample_sizes(self) -> NDArray[np.intp]:
        return np.bincount(self.item_idx, minlength=len(self.items))

    @property
    def correct_counts(self) -> NDArray[np.intp]:
        return np.bincount(self.item_idx[self.correct], minlength=len(self.items))

    def subset(self, item_indices: NDArray[np.intp]) -> "ResponseData":
        item_map = np.full(len(self.items), -1, dtype=np.intp)
        item_map[item_indices] = np.arange(len(item_indices))
        items = item_map[self.item_idx]
        keep = items >= 0
        users, user_idx = np.unique(self.user_idx[keep], return_inverse=True)
        return ResponseData(
            user_idx, items[keep], self.correct[keep], tuple(self.items[i] for i in item_indices), len(users)
        )


@dataclass(frozen=True)
class Responses:
    data: ResponseData
    dropped_repeats: int
    snapshot: Snapshot


def _read_versions(path: Path) -> pd.Series:
    try:
        if path.suffix.lower() == ".csv":
            versions = pd.read_csv(path, usecols=[VERSION], dtype={VERSION: "string"}, keep_default_na=False)[
                VERSION
            ].str.strip()
            if versions.str.fullmatch(r"[+]?[0-9]+").all():
                return pd.Series([int(value) for value in versions], index=versions.index, dtype=object)
            raise ValueError
        return pd.read_parquet(path, columns=[VERSION])[VERSION]
    except (OSError, ValueError, TypeError, KeyError):
        raise DatasetSchemaError(
            f"Snapshot phải có cột {VERSION} đọc được và chứa số nguyên dương."
        ) from None


def load_responses(path: Path, manifest_path: Path, *, required_source: Source | None = None) -> Responses:
    snapshot = load_snapshot(
        path, manifest_path, for_experiment=True, allow_repeats=True, required_source=required_source
    )
    versions = _read_versions(path)
    if file_sha256(path) != snapshot.sha256:
        raise SnapshotMismatchError("Nội dung snapshot đã thay đổi khi đọc phiên bản câu hỏi.")
    frame = snapshot.frame
    if (
        not frame.index.is_unique
        or not versions.index.is_unique
        or len(versions) != len(frame)
        or not frame.index.isin(versions.index).all()
    ):
        raise DatasetSchemaError("Không thể ghép phiên bản câu hỏi theo chỉ mục dòng của snapshot.")
    if not versions.map(
        lambda value: isinstance(value, Integral) and not isinstance(value, bool) and value >= 1
    ).all():
        raise DatasetSchemaError(f"Cột {VERSION} phải chứa số nguyên dương.")

    first = frame.assign(question_version=versions).drop_duplicates(["user_id", "item_id", VERSION])
    keys = [(item, int(version)) for item, version in zip(first["item_id"], first[VERSION], strict=True)]
    items = tuple(sorted(set(keys)))
    lookup = {key: index for index, key in enumerate(items)}
    users, user_ids = pd.factorize(first["user_id"])
    data = ResponseData(
        users.astype(np.intp, copy=False),
        np.fromiter((lookup[key] for key in keys), dtype=np.intp, count=len(keys)),
        first["correct"].to_numpy(dtype=bool),
        items,
        len(user_ids),
    )
    return Responses(data, len(frame) - len(first), snapshot)
