# AI / Research Plan

## Research questions
1. Does behavioral telemetry improve KT prediction over correctness-only baselines?
2. Which behavioral features contribute most (ablation)?
3. Can adaptive selection maintain diagnostic quality while reducing question count?
4. Does BAKT + IRT outperform simpler selection policies?
5. Which learning/process anomaly signals are reliable enough to show teachers, at what minimum sample and confidence?
6. Do personalized improvement assignments measurably improve mastery balance or reduce workload versus common practice sets?

## Proposed model
BAKT: item/concept embeddings + correctness + item difficulty + elapsed time + answer changes + revisit/skip + exam-state features -> fusion -> GRU/Transformer -> prediction/mastery/behavior heads.

## Baselines
BKT, DKT, SAKT/attention baseline, correctness-only same-encoder.

See the [baseline experiment protocol](kt-baselines.md) for the shared split, targets and registry.

## Data
- EdNet for research benchmark (CC BY-NC 4.0; research use).
- Synthetic CBT events for pipeline validation.
- Vietnamese pilot for validation if consent/privacy conditions are satisfied.

## Metrics
AUC, Accuracy, F1, NLL/LogLoss, Brier Score, ECE; IRT parameter stability; questions-to-confidence for adaptive policy; anomaly precision/recall and false-positive rate; teacher accept/modify/reject rate; completion, mastery delta, radar-balance delta và workload reduction.

Integrity risk is a separate safety-support signal, not a research claim that the model can determine cheating. Evaluation must report false positives by scenario and preserve human review.

## MLOps
MLflow tracks dataset snapshot, git commit, hyperparameters, metrics and artifacts. Inference output stores modelVersion and featureVersion.
