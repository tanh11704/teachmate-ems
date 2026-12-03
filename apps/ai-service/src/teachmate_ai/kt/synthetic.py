from pathlib import Path

import numpy as np
import pandas as pd

from .dataset import COLUMNS, write_manifest
from .errors import ConfigError


def generate_synthetic(directory: Path, students: int, seed: int) -> Path:
    if students < 1 or not 0 <= seed < 2**32:
        raise ConfigError("Số học sinh phải dương và seed phải thuộc miền số nguyên uint32.")
    rng = np.random.default_rng(seed)
    skills, items_per_skill = 3, 5
    difficulty = rng.uniform(-0.1, 0.1, (skills, items_per_skill))
    rows = []
    for student in range(students):
        mastery = rng.random(skills) < 0.2
        for position in range(int(rng.integers(20, 31))):
            skill = int(rng.integers(skills))
            item = int(rng.integers(items_per_skill))
            probability = (0.9 if mastery[skill] else 0.2) - difficulty[skill, item]
            correct = int(rng.random() < probability)
            rows.append(
                (
                    f"synthetic-{student:06}",
                    f"item-{skill}-{item}",
                    f"skill-{skill}",
                    1_700_000_000_000 + 1_000 * position,
                    correct,
                )
            )
            mastery[skill] = mastery[skill] or rng.random() < 0.2
    directory.mkdir(parents=True, exist_ok=True)
    path = directory / "interactions.parquet"
    pd.DataFrame(rows, columns=COLUMNS).to_parquet(path, engine="pyarrow", index=False)
    write_manifest(path, "synthetic", "CC0-1.0", "single")
    return path
