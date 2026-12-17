import hashlib
from pathlib import Path
from typing import Annotated, Self

from pydantic import Field, PositiveFloat, PositiveInt, StringConstraints, model_validator

from ..kt.config import DatasetConfig, NonEmpty, RegistryConfig, Seed, Settings, canonical_json, load_settings


class PriorConfig(Settings):
    difficulty: float
    pseudo_correct: PositiveFloat
    pseudo_incorrect: PositiveFloat


class EstimationConfig(Settings):
    quadrature_points: Annotated[int, Field(ge=11)]
    max_iterations: PositiveInt
    tolerance: PositiveFloat
    bootstrap_replicates: Annotated[int, Field(ge=2)]


class SimpleStatsGate(Settings):
    min_responses: PositiveInt


class OnePlGate(SimpleStatsGate):
    min_correct: PositiveInt
    min_incorrect: PositiveInt
    max_abs_difficulty: PositiveFloat
    max_difficulty_sd: PositiveFloat
    max_rmsd: Annotated[float, Field(gt=0, le=1)]
    min_converged_fraction: Annotated[float, Field(gt=0, le=1)]


class TwoPlGate(OnePlGate):
    min_discrimination: PositiveFloat
    max_discrimination: PositiveFloat
    max_discrimination_sd: PositiveFloat
    min_bic_improvement: Annotated[float, Field(ge=0)]

    @model_validator(mode="after")
    def check_discrimination_range(self) -> Self:
        if self.min_discrimination >= self.max_discrimination:
            raise ValueError("Ngưỡng dưới của độ phân biệt phải nhỏ hơn ngưỡng trên.")
        return self


class GatesConfig(Settings):
    policy_version: Annotated[NonEmpty, StringConstraints(strip_whitespace=True)]
    simple_stats: SimpleStatsGate
    one_pl: OnePlGate
    two_pl: TwoPlGate

    @model_validator(mode="after")
    def check_sample_order(self) -> Self:
        if not self.simple_stats.min_responses <= self.one_pl.min_responses <= self.two_pl.min_responses:
            raise ValueError("Ngưỡng cỡ mẫu phải tăng dần theo bậc hiệu chỉnh.")
        return self


class IrtConfig(Settings):
    experiment_name: NonEmpty
    seed: Seed
    dataset: DatasetConfig
    registry: RegistryConfig
    prior: PriorConfig
    estimation: EstimationConfig
    gates: GatesConfig
    register_candidate: bool = False

    @model_validator(mode="after")
    def check_candidate_experiment(self) -> Self:
        if self.register_candidate and self.experiment_name != "teachmate-irt":
            raise ValueError("Đăng ký ứng viên IRT yêu cầu experiment teachmate-irt.")
        return self

    def config_hash(self) -> str:
        return hashlib.sha256(canonical_json(self.model_dump(exclude={"register_candidate"}))).hexdigest()


def load_config(path: Path) -> IrtConfig:
    return load_settings(path, IrtConfig)
