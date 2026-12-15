import hashlib
import json
import math
from pathlib import Path
from typing import Annotated, Self, TypeVar
from urllib.parse import urlsplit

import yaml
from pydantic import (
    BaseModel,
    ConfigDict,
    Field,
    PositiveInt,
    ValidationError,
    field_validator,
    model_validator,
)

from .errors import ConfigError

Seed = Annotated[int, Field(strict=True, ge=0, le=2**32 - 1)]
Fraction = Annotated[float, Field(strict=True, gt=0, lt=1)]
NonEmpty = Annotated[str, Field(min_length=1)]


class Settings(BaseModel):
    model_config = ConfigDict(extra="forbid", frozen=True, strict=True, allow_inf_nan=False)


class DatasetConfig(Settings):
    path: NonEmpty
    manifest_path: NonEmpty


class SplitConfig(Settings):
    path: NonEmpty
    seed: Seed
    train_fraction: Fraction
    valid_fraction: Fraction
    test_fraction: Fraction
    min_interactions_per_student: Annotated[int, Field(ge=2)]

    @property
    def fractions(self) -> dict[str, float]:
        return {"train": self.train_fraction, "valid": self.valid_fraction, "test": self.test_fraction}

    @model_validator(mode="after")
    def check_fractions(self) -> Self:
        if not math.isclose(sum(self.fractions.values()), 1, rel_tol=0, abs_tol=1e-9):
            raise ValueError("Tổng tỉ lệ train, valid và test phải bằng 1.")
        return self


class EvaluationConfig(Settings):
    max_seq_len: Annotated[int, Field(ge=2)]


class BktConfig(Settings):
    max_iterations: PositiveInt
    tolerance: Annotated[float, Field(gt=0)]


class DeepConfig(Settings):
    dropout: Annotated[float, Field(ge=0, lt=1)]
    lr: Annotated[float, Field(gt=0)]
    batch_size: PositiveInt
    max_epochs: PositiveInt
    patience: PositiveInt


class DktConfig(DeepConfig):
    hidden_size: PositiveInt


class SaktConfig(DeepConfig):
    embed_dim: PositiveInt
    num_heads: PositiveInt

    @model_validator(mode="after")
    def check_heads(self) -> Self:
        if self.embed_dim % self.num_heads:
            raise ValueError("embed_dim phải chia hết cho num_heads.")
        return self


class BaktConfig(DeepConfig):
    embed_dim: PositiveInt
    hidden_size: PositiveInt
    aux_weight: Annotated[float, Field(ge=0)]


class ModelsConfig(Settings):
    bkt: BktConfig
    dkt: DktConfig
    sakt: SaktConfig
    # BAKT and its no-behaviour ablation; needs a snapshot with BAKT columns (bakt-prepare)
    bakt: BaktConfig | None = None


class RegistryConfig(Settings):
    tracking_uri: NonEmpty
    registered_model_prefix: Annotated[str, Field(pattern=r"^[a-z0-9][a-z0-9_-]*$")]

    @field_validator("tracking_uri")
    @classmethod
    def check_no_credentials(cls, value: str) -> str:
        uri = urlsplit(value)
        if uri.username is not None or uri.query or uri.fragment:
            raise ValueError(
                "Cấu hình tracking URI không chứa thông tin xác thực. Dùng biến môi trường MLflow."
            )
        return value


class ExperimentConfig(Settings):
    experiment_name: NonEmpty
    seed: Seed
    dataset: DatasetConfig
    split: SplitConfig
    evaluation: EvaluationConfig
    models: ModelsConfig
    registry: RegistryConfig

    def config_hash(self) -> str:
        return hashlib.sha256(canonical_json(self.model_dump())).hexdigest()


def canonical_json(value: object) -> bytes:
    return json.dumps(value, sort_keys=True, ensure_ascii=False, separators=(",", ":")).encode("utf-8")


T = TypeVar("T", bound=Settings)


def load_settings(path: Path, model: type[T]) -> T:
    try:
        return model.model_validate(yaml.safe_load(path.read_text(encoding="utf-8")))
    except ValidationError as error:
        fields = ", ".join(".".join(map(str, issue["loc"])) or "YAML" for issue in error.errors())
        raise ConfigError(f"Cấu hình thiếu hoặc sai ở trường {fields}.") from None
    except (OSError, UnicodeError, yaml.YAMLError):
        raise ConfigError("Không đọc được tệp cấu hình YAML.") from None


def load_config(path: Path) -> ExperimentConfig:
    return load_settings(path, ExperimentConfig)
