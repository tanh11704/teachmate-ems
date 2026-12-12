class ExperimentError(Exception):
    """An expected experiment failure with a safe message for the CLI."""

    code: str


class DatasetNotFoundError(ExperimentError):
    code = "DATASET_NOT_FOUND"


class DatasetSchemaError(ExperimentError):
    code = "DATASET_SCHEMA_INVALID"


class BehavioralFeatureSchemaError(ExperimentError):
    code = "BEHAVIORAL_FEATURE_SCHEMA_INVALID"


class SnapshotMismatchError(ExperimentError):
    code = "DATASET_SNAPSHOT_MISMATCH"


class InsufficientDataError(ExperimentError):
    code = "INSUFFICIENT_DATA"


class SplitLeakageError(ExperimentError):
    code = "SPLIT_LEAKAGE"


class TestSetAccessError(ExperimentError):
    code = "TEST_SET_ACCESS_FORBIDDEN"


class DirtyWorkingTreeError(ExperimentError):
    code = "GIT_TREE_DIRTY"


class ConfigError(ExperimentError):
    code = "CONFIG_INVALID"


class PilotConsentError(ExperimentError):
    code = "PILOT_CONSENT_REQUIRED"
