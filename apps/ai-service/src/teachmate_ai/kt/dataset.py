import hashlib
from dataclasses import dataclass
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Annotated, Literal

import numpy as np
import pandas as pd
from pandas.api.types import is_bool_dtype, is_integer_dtype
from pydantic import Field, ValidationError, field_validator

from .config import Settings, canonical_json
from .errors import (
    ConfigError,
    DatasetNotFoundError,
    DatasetSchemaError,
    PilotConsentError,
    SnapshotMismatchError,
)

COLUMNS = ("user_id", "item_id", "skill_id", "timestamp", "correct")
ID_COLUMNS = COLUMNS[:3]
# Optional BAKT columns: point-in-time behavioural features of each row (behavioral_features v1, without
# `correct`, which is the label column) and their masks. Baselines ignore them.
BAKT_VALUE_COLUMNS = ("difficulty_index", "elapsed_seconds", "answer_changes", "skipped", "revisits")
BAKT_COLUMNS = (*BAKT_VALUE_COLUMNS, *(f"{name}_mask" for name in BAKT_VALUE_COLUMNS))
Source = Literal["ednet", "synthetic", "pilot"]
Sha256 = Annotated[str, Field(pattern=r"^[0-9a-f]{64}$")]


class SnapshotManifest(Settings):
    schemaVersion: Literal[1]
    snapshotId: Annotated[str, Field(min_length=1)]
    source: Source
    license: Annotated[str, Field(min_length=1)]
    createdAt: str
    sha256: Sha256
    rowCount: Annotated[int, Field(ge=0)]
    skillMapping: Literal["first_tag", "single"] = "first_tag"

    @field_validator("createdAt")
    @classmethod
    def check_utc(cls, value: str) -> str:
        if datetime.fromisoformat(value).utcoffset() != timedelta(0):
            raise ValueError("createdAt phải theo UTC.")
        return value


@dataclass(frozen=True)
class Snapshot:
    frame: pd.DataFrame
    manifest: SnapshotManifest
    sha256: str


def manifest_path_for(path: Path) -> Path:
    return path.with_suffix(".manifest.json")


def file_sha256(path: Path) -> str:
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def read_frame(path: Path, *, allow_repeats: bool = False) -> pd.DataFrame:
    try:
        match path.suffix.lower():
            case ".csv":
                frame = pd.read_csv(path, dtype=dict.fromkeys(ID_COLUMNS, "string"), keep_default_na=False)
            case ".parquet":
                frame = pd.read_parquet(path)
            case _:
                raise DatasetSchemaError("Snapshot phải là tệp CSV hoặc Parquet.")
    except FileNotFoundError:
        raise DatasetNotFoundError("Chưa có tệp dữ liệu snapshot cục bộ.") from None
    except (OSError, ValueError, TypeError):
        raise DatasetSchemaError("Không đọc được nội dung tệp snapshot.") from None

    missing = set(COLUMNS).difference(frame.columns)
    if missing:
        raise DatasetSchemaError(f"Snapshot thiếu cột {', '.join(sorted(missing))}.")
    present = [name for name in BAKT_COLUMNS if name in frame.columns]
    if present and len(present) != len(BAKT_COLUMNS):
        raise DatasetSchemaError("Snapshot có cột BAKT nhưng thiếu một phần; cần đủ giá trị và mask.")
    frame = frame.loc[:, [*COLUMNS, *present]]
    if frame.isna().any().any():
        raise DatasetSchemaError("Snapshot có ô trống trong cột bắt buộc.")
    for name in ID_COLUMNS:
        if not frame[name].map(lambda value: isinstance(value, str) and bool(value.strip())).all():
            raise DatasetSchemaError(f"Cột {name} phải chứa chuỗi có giá trị.")
        frame[name] = frame[name].astype("string")
    multi_skill_rows = int(frame["skill_id"].str.contains(";", regex=False).sum())
    if multi_skill_rows:
        raise DatasetSchemaError(f"Có {multi_skill_rows} dòng vi phạm quy tắc một skill.")
    timestamps = frame["timestamp"]
    if len(frame) and (
        not is_integer_dtype(timestamps) or timestamps.min() < -(2**63) or timestamps.max() > 2**63 - 1
    ):
        raise DatasetSchemaError("Cột timestamp phải là số nguyên int64 theo mili giây UTC.")
    correct = frame["correct"]
    if len(frame) and (
        is_bool_dtype(correct) or not is_integer_dtype(correct) or not correct.isin([0, 1]).all()
    ):
        raise DatasetSchemaError("Cột correct chỉ chấp nhận số nguyên 0 hoặc 1.")
    if not allow_repeats:
        duplicates = int(frame.duplicated(["user_id", "timestamp", "item_id"]).sum())
        if duplicates:
            raise DatasetSchemaError(f"Snapshot có {duplicates} dòng tương tác trùng lặp.")
    frame = frame.astype({"timestamp": "int64", "correct": "int8"})
    if present:
        values = frame.loc[:, list(BAKT_VALUE_COLUMNS)]
        masks = frame.loc[:, [f"{name}_mask" for name in BAKT_VALUE_COLUMNS]]
        if not np.isfinite(values.to_numpy(dtype=float)).all() or (values < 0).any().any():
            raise DatasetSchemaError("Cột BAKT phải là số hữu hạn không âm.")
        if not masks.isin([0, 1]).all().all():
            raise DatasetSchemaError("Cột mask BAKT chỉ chấp nhận 0 hoặc 1.")
        frame = frame.astype({**dict.fromkeys(BAKT_VALUE_COLUMNS, "float32"), **dict.fromkeys(masks, "int8")})
    # Stable sorts retain source order among ties within a student.
    return frame.sort_values("timestamp", kind="stable").sort_values("user_id", kind="stable")


def load_snapshot(
    path: Path,
    manifest_path: Path,
    *,
    for_experiment: bool = False,
    allow_repeats: bool = False,
    required_source: Source | None = None,
) -> Snapshot:
    if not path.is_file() or not manifest_path.is_file():
        raise DatasetNotFoundError("Chưa có tệp dữ liệu hoặc manifest snapshot cục bộ.")
    try:
        manifest = SnapshotManifest.model_validate_json(manifest_path.read_bytes())
        if for_experiment and manifest.source == "pilot":
            raise PilotConsentError(
                "Dữ liệu pilot cần phê duyệt consent Research / Model Training theo D21-TM-171."
            )
        if required_source is not None and manifest.source != required_source:
            raise ConfigError(f"Policy hiện tại chỉ cho phép snapshot có nguồn {required_source}.")
        digest = file_sha256(path)
    except FileNotFoundError:
        raise DatasetNotFoundError("Chưa có tệp dữ liệu hoặc manifest snapshot cục bộ.") from None
    except (OSError, ValidationError):
        raise DatasetSchemaError("Manifest snapshot sai schema v1 hoặc không đọc được.") from None
    if digest != manifest.sha256:
        raise SnapshotMismatchError("SHA-256 của tệp dữ liệu khác giá trị trong manifest.")
    frame = read_frame(path, allow_repeats=allow_repeats)
    if len(frame) != manifest.rowCount or file_sha256(path) != digest:
        raise SnapshotMismatchError("Nội dung snapshot đã thay đổi hoặc số dòng khác manifest.")
    return Snapshot(frame, manifest, digest)


def write_manifest(
    path: Path,
    source: Source,
    license: str,
    skill_mapping: Literal["first_tag", "single"] = "first_tag",
    *,
    allow_repeats: bool = False,
) -> SnapshotManifest:
    if not path.is_file():
        raise DatasetNotFoundError("Chưa có tệp dữ liệu để tạo manifest.")
    digest = file_sha256(path)
    row_count = len(read_frame(path, allow_repeats=allow_repeats))
    if file_sha256(path) != digest:
        raise SnapshotMismatchError("Tệp dữ liệu đã thay đổi trong khi tạo manifest.")
    try:
        manifest = SnapshotManifest(
            schemaVersion=1,
            snapshotId=f"{source}-{digest}",
            source=source,
            license=license,
            createdAt=datetime.now(timezone.utc).isoformat(),
            sha256=digest,
            rowCount=row_count,
            skillMapping=skill_mapping,
        )
    except ValidationError:
        raise DatasetSchemaError("Thông tin để tạo manifest snapshot sai schema v1.") from None
    manifest_path_for(path).write_bytes(canonical_json(manifest.model_dump()) + b"\n")
    return manifest
