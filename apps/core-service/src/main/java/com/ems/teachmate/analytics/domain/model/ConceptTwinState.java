package com.ems.teachmate.analytics.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record ConceptTwinState(
    UUID conceptId,
    String policyVersion,
    Estimate estimate,
    Instant asOf,
    Instant computedAt,
    UUID triggerAttemptId) {

  public record Estimate(
      Maturity maturity, int attemptCount, int validItemCount, BigDecimal masteryEstimate) {
    public Estimate {
      Objects.requireNonNull(maturity);
      boolean sufficient = maturity == Maturity.EMERGING || maturity == Maturity.ESTABLISHED;
      if (attemptCount < 0
          || validItemCount < attemptCount
          || sufficient != (masteryEstimate != null)
          || (masteryEstimate != null
              && (masteryEstimate.signum() < 0 || masteryEstimate.compareTo(BigDecimal.ONE) > 0))) {
        throw new IllegalArgumentException("Invalid Student Twin estimate");
      }
    }
  }
}
