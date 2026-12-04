from pathlib import Path

import numpy as np

from teachmate_ai.kt.metrics import evaluate
from teachmate_ai.kt.models.bkt import Bkt
from teachmate_ai.kt.sequences import Vocabulary, build_sequences, target_mask
from teachmate_ai.kt.splits import load_split


def test_bkt_parameters_predictions_and_artifact(prepared_config, synthetic_snapshot, tmp_path):
    config = prepared_config
    split = load_split(Path(config.split.path), synthetic_snapshot)
    vocab = Vocabulary.from_train(split.train)
    train = build_sequences(split.train, vocab).students
    valid = build_sequences(split.valid, vocab).students
    model = Bkt(config.models.bkt)
    assert model.fit(train, valid, config.seed).best_epoch <= config.models.bkt.max_iterations
    test = build_sequences(
        split.sealed_test.open_for_final_evaluation(split.selection.freeze()), vocab
    ).students
    result = model.predict(test)
    assert result.keys == target_mask(test).keys
    assert evaluate(target_mask(test).labels, result.probabilities)["auc"] > 0.5
    for initial, learn, guess, slip in model.parameters.values():
        assert 0 < initial < 1 and 0 < learn < 1 and 0 < guess < 0.5 and 0 < slip < 0.5
    restored = Bkt.load(model.save(tmp_path)[0])
    np.testing.assert_array_equal(restored.predict(test).probabilities, result.probabilities)
    duplicate = Bkt(config.models.bkt)
    duplicate.fit(train, valid, config.seed)
    np.testing.assert_array_equal(duplicate.predict(test).probabilities, result.probabilities)
