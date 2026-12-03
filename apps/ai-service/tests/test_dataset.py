import json

import pandas as pd
import pytest

from teachmate_ai.kt.dataset import load_snapshot, manifest_path_for, write_manifest
from teachmate_ai.kt.errors import (
    DatasetNotFoundError,
    DatasetSchemaError,
    PilotConsentError,
    SnapshotMismatchError,
)
from teachmate_ai.kt.synthetic import generate_synthetic

CSV = "user_id,item_id,skill_id,timestamp,correct\n02,0002,s,8,0\n01,0003,s,20,1\n01,0001,s,20,0\n01,0004,s,9,0\n"


def test_synthetic_snapshot_is_deterministic(tmp_path, synthetic_path, synthetic_snapshot):
    second = generate_synthetic(tmp_path / "again", 40, 7)
    assert second.read_bytes() == synthetic_path.read_bytes()
    assert synthetic_snapshot.manifest.sha256 == synthetic_snapshot.sha256
    assert synthetic_snapshot.manifest.rowCount == len(synthetic_snapshot.frame)
    assert synthetic_snapshot.manifest.skillMapping == "single"


def test_csv_sorted_stably_and_ids_preserved(csv_snapshot):
    csv_snapshot.write_text(CSV, encoding="utf-8")
    write_manifest(csv_snapshot, "synthetic", "CC0-1.0")
    snapshot = load_snapshot(csv_snapshot, manifest_path_for(csv_snapshot))
    assert snapshot.frame.item_id.tolist() == ["0004", "0003", "0001", "0002"]
    assert snapshot.frame.user_id.tolist() == ["01", "01", "01", "02"]


@pytest.mark.parametrize(
    "data",
    [
        "user_id,item_id,timestamp,correct\n01,02,8,0\n",
        "user_id,item_id,skill_id,timestamp,correct\n01,,s,8,0\n",
        CSV.replace("0002,s,8,0", "0002,s,8,2"),
        CSV.replace("0002,s,8,0", "0002,s,8.5,0"),
        CSV + "02,0002,s,8,1\n",
    ],
)
def test_snapshot_rejects_invalid_interactions(csv_snapshot, data):
    csv_snapshot.write_text(data, encoding="utf-8")
    with pytest.raises(DatasetSchemaError):
        write_manifest(csv_snapshot, "synthetic", "CC0-1.0")


def test_parquet_null_is_rejected(tmp_path):
    path = tmp_path / "null.parquet"
    pd.DataFrame(
        {"user_id": ["u"], "item_id": ["i"], "skill_id": [None], "timestamp": [1], "correct": [0]}
    ).to_parquet(path)
    with pytest.raises(DatasetSchemaError):
        write_manifest(path, "synthetic", "CC0-1.0")


def test_multitag_error_only_reports_count(csv_snapshot):
    csv_snapshot.write_text(CSV.replace("0002,s,", "0002,secret-a;secret-b,"), encoding="utf-8")
    with pytest.raises(DatasetSchemaError) as error:
        write_manifest(csv_snapshot, "ednet", "CC BY-NC 4.0")
    assert str(error.value) == "Có 1 dòng vi phạm quy tắc một skill."


def test_missing_and_changed_snapshot(csv_snapshot):
    manifest = manifest_path_for(csv_snapshot)
    with pytest.raises(DatasetNotFoundError):
        load_snapshot(csv_snapshot, manifest)
    csv_snapshot.write_text(CSV, encoding="utf-8")
    write_manifest(csv_snapshot, "synthetic", "CC0-1.0")
    with csv_snapshot.open("ab") as output:
        output.write(b"\n")
    with pytest.raises(SnapshotMismatchError):
        load_snapshot(csv_snapshot, manifest)


@pytest.mark.parametrize(
    ("field", "value", "error"),
    [("rowCount", 5, SnapshotMismatchError), ("skillMapping", "explode", DatasetSchemaError)],
)
def test_manifest_validation(csv_snapshot, field, value, error):
    csv_snapshot.write_text(CSV, encoding="utf-8")
    manifest = write_manifest(csv_snapshot, "synthetic", "CC0-1.0")
    manifest_file = manifest_path_for(csv_snapshot)
    manifest_file.write_text(json.dumps({**manifest.model_dump(), field: value}), encoding="utf-8")
    with pytest.raises(error):
        load_snapshot(csv_snapshot, manifest_file)


def test_pilot_metadata_valid_but_consent_required_for_experiment(csv_snapshot):
    csv_snapshot.write_text(CSV, encoding="utf-8")
    write_manifest(csv_snapshot, "pilot", "restricted")
    manifest_file = manifest_path_for(csv_snapshot)
    assert load_snapshot(csv_snapshot, manifest_file).manifest.source == "pilot"
    with pytest.raises(PilotConsentError):
        load_snapshot(csv_snapshot, manifest_file, for_experiment=True)
