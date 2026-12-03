import numpy as np
import pandas as pd

from teachmate_ai.kt.sequences import (
    UNK,
    StudentSequence,
    Vocabulary,
    build_sequences,
    sliding_windows,
    target_mask,
)


def test_vocab_only_sees_train_and_target_mask_excludes_first():
    train = pd.DataFrame(
        {"user_id": ["one", "one"], "item_id": ["i", "j"], "skill_id": ["s", "s"], "correct": [0, 1]}
    )
    valid = train.assign(skill_id=["unseen", "s"], item_id=["new", "i"])
    vocabulary = Vocabulary.from_train(train)
    encoded = build_sequences(valid, vocabulary)
    assert len(vocabulary.skills) == 1 and len(vocabulary.items) == 2
    assert encoded.students[0].skills.tolist() == [UNK, 1]
    assert encoded.students[0].items[0] == UNK
    assert encoded.unknown_skills == encoded.unknown_items == 1
    targets = target_mask(encoded.students * 2)
    assert targets.keys == ((0, 1), (1, 1))
    assert targets.labels.tolist() == [1, 1]


def test_sliding_windows_cover_all_targets_exactly_once():
    data = np.arange(24)
    sequence = StudentSequence(data, data, data % 2)
    for width in (2, 4, 8, 24, 25):
        windows = sliding_windows(sequence, width)
        assert [position for window in windows for position in range(window.start + 1, window.stop)] == list(
            range(1, len(data))
        )
        assert all(2 <= window.stop - window.start <= width for window in windows)
