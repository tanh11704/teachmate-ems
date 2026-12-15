"""Telemetry observations -> BAKT training snapshot, through behavioral_features v1 (TM-84).

Each answered item becomes one snapshot row. Its behavioural values are replayed at the moment the
student's NEXT item opens (the latest moment they can be used as history), so a feature can only hold
observations that were available before that prediction. The label `correct` is the graded result.
Baselines (BKT/DKT/SAKT) read the same snapshot and ignore the BAKT columns, so all models share one
split and one set of targets.
"""

from pathlib import Path

import numpy as np
import pandas as pd

from .behavioral_features import FEATURE_NAMES, FEATURE_VERSION, build_training_features
from .dataset import BAKT_VALUE_COLUMNS, COLUMNS, Source, write_manifest
from .errors import DatasetSchemaError
from .synthetic_bakt import _iso, observation_items

LAST_ITEM_HORIZON_MS = 86_400_000


def prepare_bakt_snapshot(
    events_path: Path, items_path: Path, out: Path, source: Source, license: str
) -> Path:
    events = pd.read_parquet(events_path)
    items = pd.read_parquet(items_path).set_index("item_id")
    grouped = observation_items(events)
    if any(opened is None for _, _, opened, _ in grouped):
        raise DatasetSchemaError("Có câu không có quan sát question.opened.")
    order = sorted(range(len(grouped)), key=lambda i: (grouped[i][0], grouped[i][2]))
    examples, keys = [], []
    for position, index in enumerate(order):
        user, item, opened, record = grouped[index]
        following = order[position + 1] if position + 1 < len(order) else None
        if following is not None and grouped[following][0] == user:
            as_of = grouped[following][2]
        else:
            as_of = opened + LAST_ITEM_HORIZON_MS
        examples.append((record, _iso(as_of)))
        keys.append((user, item, opened))
    features = build_training_features(examples, feature_version=FEATURE_VERSION)
    values = np.array([f.values for f in features], dtype=np.float64)
    masks = np.array([f.mask for f in features], dtype=np.int8)
    column = {name: i for i, name in enumerate(FEATURE_NAMES)}
    if not masks[:, column["correct"]].all():
        raise DatasetSchemaError("Có câu chưa có kết quả chấm tại mốc dùng làm lịch sử.")

    frame = pd.DataFrame(keys, columns=["user_id", "item_id", "timestamp"])
    frame["skill_id"] = items.loc[frame.item_id, "skill_id"].to_numpy()
    frame["correct"] = values[:, column["correct"]].astype(np.int64)
    for name in BAKT_VALUE_COLUMNS:
        frame[name] = values[:, column[name]].astype(np.float32)
        frame[f"{name}_mask"] = masks[:, column[name]]
    frame = frame.loc[:, [*COLUMNS, *frame.columns.difference(COLUMNS, sort=False)]]
    frame["timestamp"] = frame["timestamp"].astype(np.int64)
    out.parent.mkdir(parents=True, exist_ok=True)
    frame.to_parquet(out, engine="pyarrow", index=False)
    write_manifest(out, source, license, "single")
    return out
