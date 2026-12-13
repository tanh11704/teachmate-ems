package com.ems.teachmate.analytics.domain.service;

import com.ems.teachmate.analytics.domain.model.ConceptEvidence;
import com.ems.teachmate.analytics.domain.model.ConceptTwinState.Estimate;
import com.ems.teachmate.analytics.domain.model.EvidenceQuality;
import com.ems.teachmate.analytics.domain.model.Maturity;
import com.ems.teachmate.analytics.domain.model.MaturityPolicy;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class MaturityClassifier {
  private MaturityClassifier() {}

  public static Estimate classify(
      List<ConceptEvidence> evidence, MaturityPolicy policy, Instant now) {
    Map<UUID, ConceptEvidence> latest = new HashMap<>();
    for (ConceptEvidence row : evidence) {
      latest.merge(
          row.attemptId(),
          row,
          (left, right) -> left.scoreVersion() > right.scoreVersion() ? left : right);
    }
    List<ConceptEvidence> valid =
        latest.values().stream()
            .filter(row -> row.quality() == EvidenceQuality.VALID && !row.observedAt().isAfter(now))
            .toList();
    if (valid.isEmpty()) return new Estimate(Maturity.NEW, 0, 0, null);

    List<ConceptEvidence> counted =
        policy.configured()
            ? valid.stream()
                .filter(
                    row ->
                        Duration.between(row.observedAt(), now).compareTo(policy.maxEvidenceAge())
                            <= 0)
                .toList()
            : valid;
    int attempts = counted.size();
    int items = counted.stream().mapToInt(ConceptEvidence::itemCount).sum();
    if (!policy.configured()
        || attempts < policy.emergingMinAttempts()
        || items < policy.emergingMinValidItems()) {
      return new Estimate(Maturity.INSUFFICIENT_DATA, attempts, items, null);
    }
    Maturity maturity =
        attempts >= policy.establishedMinAttempts() && items >= policy.establishedMinValidItems()
            ? Maturity.ESTABLISHED
            : Maturity.EMERGING;
    BigDecimal earned =
        counted.stream().map(ConceptEvidence::earnedScore).reduce(BigDecimal.ZERO, BigDecimal::add);
    BigDecimal max =
        counted.stream().map(ConceptEvidence::maxScore).reduce(BigDecimal.ZERO, BigDecimal::add);
    return new Estimate(maturity, attempts, items, earned.divide(max, 4, RoundingMode.HALF_UP));
  }
}
