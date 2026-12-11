import json
from collections import defaultdict
from pathlib import Path

import numpy as np

from ..config import BktConfig, canonical_json
from ..metrics import evaluate
from ..sequences import StudentSequence, target_mask
from .base import FitReport, Predictions

EPSILON = 1e-6


def _em(sequences: list[np.ndarray], config: BktConfig) -> tuple[np.ndarray, int]:
    params = np.array([0.2, 0.15, 0.2, 0.1])
    for iteration in range(1, config.max_iterations + 1):
        initial, learn, guess, slip = params
        transition = np.array([[1 - learn, learn], [0, 1]])
        emission = np.array([[1 - guess, guess], [slip, 1 - slip]])
        initial_known = learned = learn_opportunities = 0.0
        wrong_known = right_unknown = known = unknown = 0.0
        for observations in sequences:
            likelihood = emission[:, observations].T
            forward = np.empty_like(likelihood)
            scales = np.empty(len(observations))
            prior = np.array([1 - initial, initial])
            for time, row in enumerate(likelihood):
                posterior = prior * row
                scales[time] = posterior.sum()
                forward[time] = posterior / scales[time]
                prior = forward[time] @ transition

            backward = np.ones(2)
            for time in reversed(range(len(observations))):
                if time + 1 < len(observations):
                    next_likelihood = likelihood[time + 1] * backward / scales[time + 1]
                    joint = forward[time, :, None] * transition * next_likelihood
                    learned += joint[0, 1]
                    learn_opportunities += joint[0].sum()
                    backward = transition @ next_likelihood
                mastery = forward[time] * backward
                unknown += mastery[0]
                known += mastery[1]
                right_unknown += mastery[0] * observations[time]
                wrong_known += mastery[1] * (1 - observations[time])
            initial_known += mastery[1]

        updated = np.clip(
            [
                initial_known / len(sequences),
                learned / learn_opportunities if learn_opportunities > 0 else learn,
                right_unknown / unknown,
                wrong_known / known,
            ],
            EPSILON,
            [1 - EPSILON, 1 - EPSILON, 0.5 - EPSILON, 0.5 - EPSILON],
        )
        if np.max(np.abs(updated - params)) <= config.tolerance:
            return updated, iteration
        params = updated
    return params, config.max_iterations


class Bkt:
    name = "bkt"

    def __init__(self, config: BktConfig) -> None:
        self.config = config
        self.parameters: dict[int, np.ndarray] = {}
        self.fallback: np.ndarray

    def fit(self, train: list[StudentSequence], valid: list[StudentSequence], seed: int) -> FitReport:
        observations = defaultdict(list)
        for sequence in train:
            by_skill = defaultdict(list)
            for skill, correct in zip(sequence.skills, sequence.correct, strict=True):
                by_skill[int(skill)].append(correct)
            for skill, labels in by_skill.items():
                observations[skill].append(np.asarray(labels))
        fits = {skill: _em(labels, self.config) for skill, labels in observations.items()}
        self.parameters = {skill: params for skill, (params, _) in fits.items()}
        self.fallback = np.mean(list(self.parameters.values()), axis=0)
        predictions = self.predict(valid)
        return FitReport(
            max(iteration for _, iteration in fits.values()),
            evaluate(target_mask(valid).labels, predictions.probabilities, "valid"),
        )

    def predict(self, sequences: list[StudentSequence]) -> Predictions:
        keys, probabilities = [], []
        for student, sequence in enumerate(sequences):
            priors: dict[int, float] = {}
            for position, (skill, correct) in enumerate(zip(sequence.skills, sequence.correct, strict=True)):
                initial, learn, guess, slip = self.parameters.get(skill, self.fallback)
                prior = priors.get(skill, initial)
                probability = prior * (1 - slip) + (1 - prior) * guess
                if position:
                    keys.append((student, position))
                    probabilities.append(probability)
                posterior = prior * (1 - slip) / probability if correct else prior * slip / (1 - probability)
                priors[skill] = posterior + (1 - posterior) * learn
        return Predictions(tuple(keys), np.asarray(probabilities))

    def hyperparameters(self) -> dict:
        return self.config.model_dump()

    def save(self, directory: Path) -> list[Path]:
        path = directory / "bkt_params.json"
        path.write_bytes(
            canonical_json(
                {
                    "hyperparameters": self.hyperparameters(),
                    "by_skill": {str(skill): params.tolist() for skill, params in self.parameters.items()},
                    "fallback": self.fallback.tolist(),
                }
            )
        )
        return [path]

    @classmethod
    def load(cls, path: Path) -> "Bkt":
        payload = json.loads(path.read_bytes())
        model = cls(BktConfig.model_validate(payload["hyperparameters"]))
        model.parameters = {int(skill): np.asarray(params) for skill, params in payload["by_skill"].items()}
        model.fallback = np.asarray(payload["fallback"])
        return model
