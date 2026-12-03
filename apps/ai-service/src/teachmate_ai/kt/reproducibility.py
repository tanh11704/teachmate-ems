import random
import subprocess
from pathlib import Path

import numpy as np
import torch

from .errors import DirtyWorkingTreeError


def seed_everything(seed: int) -> None:
    random.seed(seed)
    np.random.seed(seed)
    torch.manual_seed(seed)
    torch.use_deterministic_algorithms(True)
    torch.set_num_threads(1)


def git_state(repo_root: Path) -> tuple[str, bool]:
    try:
        commit = subprocess.run(
            ["git", "rev-parse", "--verify", "HEAD"],
            cwd=repo_root,
            capture_output=True,
            text=True,
            check=True,
        ).stdout.strip()
        status = subprocess.run(
            ["git", "status", "--porcelain", "--untracked-files=all"],
            cwd=repo_root,
            capture_output=True,
            check=True,
        ).stdout
    except (OSError, subprocess.CalledProcessError):
        raise DirtyWorkingTreeError("Không xác định được commit HEAD hoặc trạng thái Git.") from None
    if not commit:
        raise DirtyWorkingTreeError("Không xác định được commit HEAD của repository.")
    return commit, bool(status)
