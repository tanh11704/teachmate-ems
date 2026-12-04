from pathlib import Path

import numpy as np
import pytest
import torch

from teachmate_ai.kt.models.dkt import Dkt
from teachmate_ai.kt.models.sakt import Sakt, SaktNetwork
from teachmate_ai.kt.sequences import Vocabulary, build_sequences, target_mask
from teachmate_ai.kt.splits import load_split


@pytest.mark.parametrize(("model_class", "model_config"), [(Dkt, "dkt"), (Sakt, "sakt")])
def test_cpu_training_and_all_target_predictions_are_deterministic(
    prepared_config, synthetic_snapshot, model_class, model_config
):
    config = prepared_config
    split = load_split(Path(config.split.path), synthetic_snapshot)
    vocab = Vocabulary.from_train(split.train)
    train = build_sequences(split.train, vocab).students
    valid = build_sequences(split.valid, vocab).students
    args = (getattr(config.models, model_config), len(vocab.skills) + 1, len(vocab.items) + 1, 8)
    first, second = model_class(*args), model_class(*args)
    assert first.fit(train, valid, config.seed) == second.fit(train, valid, config.seed)
    for name, weights in first.network.state_dict().items():
        assert torch.equal(weights, second.network.state_dict()[name])
    predicted = first.predict(valid)
    assert predicted.keys == target_mask(valid).keys
    assert np.all((predicted.probabilities > 0) & (predicted.probabilities < 1))
    np.testing.assert_array_equal(predicted.probabilities, second.predict(valid).probabilities)


def test_sakt_does_not_attend_to_future_responses(config):
    model = SaktNetwork(4, 5, 8, config.models.sakt).eval()
    skills = torch.tensor([[1, 2, 1, 3, 2]])
    correct = torch.tensor([[1, 0, 1, 0, 1]])
    items = torch.tensor([[1, 3, 2, 1, 4]])
    with torch.inference_mode():
        before = model(skills, correct, skills, items)
        correct[:, 3:] = 1 - correct[:, 3:]
        after = model(skills, correct, skills, items)
    assert torch.equal(before[:, :3], after[:, :3])
    assert not torch.equal(before[:, 3:], after[:, 3:])
