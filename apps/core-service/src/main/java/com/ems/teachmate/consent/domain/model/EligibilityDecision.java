package com.ems.teachmate.consent.domain.model;

import java.time.Instant;
import java.util.UUID;

public record EligibilityDecision(
    boolean eligible,
    Reason reason,
    String jurisdiction,
    UUID policyId,
    Integer policyVersion,
    ProcessingPurpose purpose,
    Instant effectiveFrom,
    Instant effectiveTo,
    Instant evaluatedAt) {
  public enum Reason {
    CONSENT_VALID,
    INDEPENDENT_BASIS,
    NOT_REQUIRED_BY_POLICY,
    POLICY_UNKNOWN,
    JURISDICTION_UNKNOWN,
    AGE_GROUP_UNKNOWN,
    CONSENT_MISSING,
    CONSENT_EXPIRED,
    CONSENT_WITHDRAWN,
    CONSENT_DISPUTED
  }
}
