from pathlib import Path

import numpy as np
import pandas as pd

from ..kt.dataset import COLUMNS, write_manifest
from ..kt.errors import ConfigError
from .responses import VERSION

# (item ID, version, discrimination, difficulty, maximum number of students)
ITEMS = (
    ("item-01", 1, 0.45, -1.5, None),
    ("item-02", 1, 0.55, -1.2, None),
    ("item-03", 1, 0.60, -0.9, None),
    ("item-04", 1, 0.70, -0.6, None),
    ("item-05", 1, 0.45, -0.3, None),
    ("item-06", 1, 0.60, 0.0, None),
    ("item-07", 1, 2.20, 0.3, None),
    ("item-08", 1, 2.50, 0.6, None),
    ("item-09", 1, 2.60, 0.9, None),
    ("item-10", 1, 2.75, 1.2, None),
    ("item-11", 1, 2.90, 1.5, None),
    ("item-11", 2, 2.20, 0.0, None),
    ("item-medium", 1, 1.00, 0.0, 120),
    ("item-small", 1, 1.00, 0.0, 20),
    ("item-sparse", 1, 1.00, 0.0, 3),
)


def generate_synthetic(directory: Path, students: int, seed: int) -> Path:
    if students < 1 or not 0 <= seed < 2**32:
        raise ConfigError("Số học sinh phải dương và seed phải thuộc miền số nguyên uint32.")
    rng = np.random.default_rng(seed)
    theta = rng.standard_normal(students)
    rows = []
    for position, (item, version, a, b, limit) in enumerate(ITEMS):
        probability = 1 / (1 + np.exp(-a * (theta[:limit] - b)))
        responses = rng.random(len(probability)) < probability
        for student, correct in enumerate(responses):
            rows.append(
                (
                    f"synthetic-{student:06}",
                    item,
                    "skill-irt",
                    1_700_000_000_000 + position,
                    int(correct),
                    version,
                )
            )
    directory.mkdir(parents=True, exist_ok=True)
    path = directory / "interactions.parquet"
    if path.exists() or path.with_suffix(".manifest.json").exists():
        raise ConfigError("Snapshot synthetic đã tồn tại. Chọn thư mục đầu ra mới.")
    pd.DataFrame(rows, columns=(*COLUMNS, VERSION)).to_parquet(path, engine="pyarrow", index=False)
    write_manifest(path, "synthetic", "CC0-1.0", "single")
    return path
