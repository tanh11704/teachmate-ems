package com.ems.teachmate.analytics.domain.model;

import java.time.Duration;

public record MaturityPolicy(
    String version,
    boolean configured,
    Integer emergingMinAttempts,
    Integer emergingMinValidItems,
    Integer establishedMinAttempts,
    Integer establishedMinValidItems,
    Duration maxEvidenceAge) {

  public MaturityPolicy {
    if (version == null || version.isBlank()) {
      throw new IllegalArgumentException("Student Twin requires a non-blank policy version");
    }
    if (configured) {
      if (emergingMinAttempts == null
          || emergingMinValidItems == null
          || establishedMinAttempts == null
          || establishedMinValidItems == null
          || maxEvidenceAge == null) {
        throw new IllegalArgumentException(
            "Student Twin maturity thresholds must all be configured");
      }
      if (emergingMinAttempts < 2
          || establishedMinAttempts < emergingMinAttempts
          || emergingMinValidItems <= 0
          || establishedMinValidItems < emergingMinValidItems
          || maxEvidenceAge.isZero()
          || maxEvidenceAge.isNegative()) {
        throw new IllegalArgumentException("Invalid Student Twin maturity thresholds");
      }
    } else if (emergingMinAttempts != null
        || emergingMinValidItems != null
        || establishedMinAttempts != null
        || establishedMinValidItems != null
        || maxEvidenceAge != null) {
      throw new IllegalArgumentException(
          "Unconfigured Student Twin policies cannot have thresholds");
    }
  }

  public static MaturityPolicy unconfigured(String version) {
    return new MaturityPolicy(version, false, null, null, null, null, null);
  }
}
