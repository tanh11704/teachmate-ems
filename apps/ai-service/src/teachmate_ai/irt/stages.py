import math
from dataclasses import dataclass, field
from enum import StrEnum

import numpy as np
from numpy.typing import NDArray

from .config import IrtConfig, OnePlGate, TwoPlGate
from .model import Fit, Uncertainty, bootstrap, fit
from .responses import ResponseData


class Stage(StrEnum):
    PRIOR = "PRIOR"
    SIMPLE_STATS = "SIMPLE_STATS"
    ONE_PL = "ONE_PL"
    TWO_PL = "TWO_PL"


class QualityStatus(StrEnum):
    PRIOR_ONLY = "PRIOR_ONLY"
    PROVISIONAL = "PROVISIONAL"
    CALIBRATED = "CALIBRATED"


QUALITY = {
    Stage.PRIOR: QualityStatus.PRIOR_ONLY,
    Stage.SIMPLE_STATS: QualityStatus.PROVISIONAL,
    Stage.ONE_PL: QualityStatus.CALIBRATED,
    Stage.TWO_PL: QualityStatus.CALIBRATED,
}


@dataclass(frozen=True)
class StageGate:
    reasons: tuple[str, ...]
    observed: dict[str, float | None] | None = None

    def payload(self) -> dict:
        return {
            "status": "FAILED" if self.reasons else "PASSED",
            "reasons": list(self.reasons) if self.reasons else ["CRITERIA_MET"],
            "observed": self.observed,
        }


@dataclass
class ItemResult:
    question_id: str
    question_version: int
    sample_size: int
    correct_count: int
    difficulty: float
    stage: Stage = Stage.PRIOR
    discrimination: float | None = None
    standard_errors: dict[str, float] | None = None
    interval95: dict[str, tuple[float, float]] | None = None
    converged: bool | None = None
    rmsd: float | None = None
    bootstrap_converged_fraction: float | None = None
    reasons: list[str] = field(default_factory=list)
    stage_gates: dict[Stage, StageGate] = field(default_factory=dict)

    @property
    def passes_irt_gate(self) -> bool:
        return self.stage in (Stage.ONE_PL, Stage.TWO_PL)

    def record_gate(
        self, stage: Stage, reasons: list[str], observed: dict[str, float | None] | None = None
    ) -> None:
        self.reasons = reasons
        self.stage_gates[stage] = StageGate(tuple(reasons), observed)

    def payload(self) -> dict:
        return {
            "questionId": self.question_id,
            "questionVersion": self.question_version,
            "stage": self.stage,
            "qualityStatus": QUALITY[self.stage],
            "sampleSize": self.sample_size,
            "correctCount": self.correct_count,
            "incorrectCount": self.sample_size - self.correct_count,
            "difficulty": self.difficulty,
            "discrimination": self.discrimination,
            "standardErrors": self.standard_errors,
            "interval95": self.interval95,
            "converged": self.converged,
            "rmsd": self.rmsd,
            "bootstrapConvergedFraction": self.bootstrap_converged_fraction,
            "reasons": self.reasons,
            "irtGateStatus": "PASSED" if self.passes_irt_gate else "FAILED",
            "stageGates": {stage: gate.payload() for stage, gate in self.stage_gates.items()},
        }


@dataclass(frozen=True)
class CalibrationReport:
    items: list[ItemResult]
    models: dict[Stage, dict]


def _wilson(correct: int, sample: int) -> tuple[float, float]:
    z = 1.959963984540054
    rate = correct / sample
    denominator = 1 + z**2 / sample
    center = (rate + z**2 / (2 * sample)) / denominator
    margin = z * math.sqrt((rate * (1 - rate) + z**2 / (4 * sample)) / sample) / denominator
    return max(0.0, center - margin), min(1.0, center + margin)


def _sample_reasons(item: ItemResult, gate: OnePlGate) -> list[str]:
    if item.sample_size < gate.min_responses:
        return ["LOW_SAMPLE"]
    if item.correct_count < gate.min_correct or item.sample_size - item.correct_count < gate.min_incorrect:
        return ["NO_RESPONSE_VARIANCE"]
    return []


def _largest_component(data: ResponseData) -> NDArray[np.intp]:
    item_count = len(data.items)
    parent = list(range(item_count + data.user_count))
    sizes = [1] * len(parent)

    def root(node: int) -> int:
        while node != parent[node]:
            parent[node] = parent[parent[node]]
            node = parent[node]
        return node

    for user, item in zip(data.user_idx.tolist(), data.item_idx.tolist(), strict=True):
        left, right = root(item), root(item_count + user)
        if left != right:
            if sizes[left] < sizes[right]:
                left, right = right, left
            parent[right] = left
            sizes[left] += sizes[right]
    roots = [root(item) for item in range(item_count)]
    largest = max(roots, key=sizes.__getitem__)
    return np.fromiter((item for item, group in enumerate(roots) if group == largest), dtype=np.intp)


def _diagnostics(data: ResponseData, fit_result: Fit, free: NDArray[np.bool_]) -> dict:
    parameters = len(data.items) + int(free.sum()) + int((~free).any())
    likelihood = fit_result.log_likelihood
    bic = parameters * math.log(data.user_count) - 2 * likelihood
    return {
        "itemCount": len(data.items),
        "userCount": data.user_count,
        "parameterCount": parameters,
        "converged": fit_result.converged,
        "iterations": fit_result.iterations,
        "logLikelihood": likelihood if math.isfinite(likelihood) else None,
        "bic": bic if math.isfinite(bic) else None,
    }


def _apply_model_gate(
    item: ItemResult, stage: Stage, model: Fit, uncertainty: Uncertainty, i: int, gate: OnePlGate
) -> None:
    a, b, rmsd = model.a[i], model.b[i], model.rmsd[i]
    difficulty_sd, discrimination_sd = uncertainty.sd[i]
    fraction = uncertainty.converged_fraction[i]
    reasons = []
    if not math.isfinite(fraction) or fraction < gate.min_converged_fraction:
        reasons.append("NOT_CONVERGED")
    valid_slope = math.isfinite(a) and a > 0
    if isinstance(gate, TwoPlGate):
        valid_slope = valid_slope and gate.min_discrimination <= a <= gate.max_discrimination
    if not (valid_slope and math.isfinite(b) and abs(b) <= gate.max_abs_difficulty):
        reasons.append("PARAMETER_OUT_OF_RANGE")
    finite_intervals = np.isfinite(uncertainty.lower[i]) & np.isfinite(uncertainty.upper[i])
    if not finite_intervals[0] or not math.isfinite(difficulty_sd) or difficulty_sd > gate.max_difficulty_sd:
        reasons.append("UNSTABLE_DIFFICULTY")
    if not math.isfinite(rmsd) or rmsd > gate.max_rmsd:
        reasons.append("POOR_FIT")
    if (
        not finite_intervals[1]
        or not math.isfinite(discrimination_sd)
        or (isinstance(gate, TwoPlGate) and discrimination_sd > gate.max_discrimination_sd)
    ):
        reasons.append("UNSTABLE_DISCRIMINATION")
    observed = {
        "difficulty": b,
        "discrimination": a,
        "difficultySd": difficulty_sd,
        "discriminationSd": discrimination_sd,
        "rmsd": rmsd,
        "bootstrapConvergedFraction": fraction,
    }
    item.record_gate(
        stage,
        reasons,
        {name: float(value) if math.isfinite(value) else None for name, value in observed.items()},
    )
    if reasons:
        return

    item.stage = stage
    item.difficulty, item.discrimination = float(b), float(a)
    item.standard_errors = {"difficulty": float(difficulty_sd), "discrimination": float(discrimination_sd)}
    item.interval95 = {
        name: (float(uncertainty.lower[i, j]), float(uncertainty.upper[i, j]))
        for j, name in enumerate(("difficulty", "discrimination"))
    }
    item.converged, item.rmsd, item.bootstrap_converged_fraction = True, float(rmsd), float(fraction)


def calibrate(data: ResponseData, config: IrtConfig) -> CalibrationReport:
    gates, prior = config.gates, config.prior
    items, candidates = [], []
    for i, ((question, version), n, r) in enumerate(
        zip(data.items, data.sample_sizes.tolist(), data.correct_counts.tolist(), strict=True)
    ):
        item = ItemResult(question, version, n, r, prior.difficulty)
        items.append(item)
        if n < gates.simple_stats.min_responses:
            item.record_gate(Stage.SIMPLE_STATS, ["LOW_SAMPLE"])
            continue
        item.record_gate(Stage.SIMPLE_STATS, [])
        item.stage = Stage.SIMPLE_STATS
        item.difficulty = math.log(n - r + prior.pseudo_incorrect) - math.log(r + prior.pseudo_correct)
        item.interval95 = {"correctRate": _wilson(r, n)}
        reasons = _sample_reasons(item, gates.one_pl)
        if reasons:
            item.record_gate(Stage.ONE_PL, reasons)
        else:
            candidates.append(i)

    models: dict[Stage, dict] = {}
    report = CalibrationReport(items, models)
    if not candidates:
        return report
    eligible = np.array(candidates, dtype=np.intp)
    connected = _largest_component(data.subset(eligible))
    for index in np.setdiff1d(eligible, eligible[connected], assume_unique=True):
        items[index].record_gate(Stage.ONE_PL, ["DISCONNECTED"])
    selected = eligible[connected]
    comparable = data.subset(selected)
    fixed = np.zeros(len(selected), dtype=bool)
    one_seed, two_seed = np.random.SeedSequence(config.seed).spawn(2)

    one = fit(comparable, fixed, config)
    models[Stage.ONE_PL] = _diagnostics(comparable, one, fixed)
    if not one.converged:
        for index in selected:
            items[index].record_gate(Stage.ONE_PL, ["NOT_CONVERGED"])
        return report
    one_uncertainty = bootstrap(comparable, fixed, config, one_seed, one)
    free = fixed.copy()
    for i, index in enumerate(selected):
        item = items[index]
        _apply_model_gate(item, Stage.ONE_PL, one, one_uncertainty, i, gates.one_pl)
        if item.stage == Stage.ONE_PL:
            reasons = _sample_reasons(item, gates.two_pl)
            if reasons:
                item.record_gate(Stage.TWO_PL, reasons)
            else:
                free[i] = True
    if not free.any():
        return report

    two = fit(comparable, free, config, start=one)
    models[Stage.TWO_PL] = _diagnostics(comparable, two, free)
    one_bic, two_bic = (models[stage]["bic"] for stage in (Stage.ONE_PL, Stage.TWO_PL))
    reason = None
    if not two.converged:
        reason = "NOT_CONVERGED"
    elif one_bic is None or two_bic is None or one_bic - two_bic < gates.two_pl.min_bic_improvement:
        reason = "NO_BIC_IMPROVEMENT"
    if reason:
        for index in selected[free]:
            items[index].record_gate(Stage.TWO_PL, [reason])
        return report

    two_uncertainty = bootstrap(comparable, free, config, two_seed, two)
    for i in np.flatnonzero(free):
        _apply_model_gate(items[selected[i]], Stage.TWO_PL, two, two_uncertainty, i, gates.two_pl)
    return report
