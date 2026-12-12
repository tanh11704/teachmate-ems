package com.ems.teachmate.consent.domain.model;

import static com.ems.teachmate.consent.domain.exception.ConsentException.Error.CONSENT_STATE_CONFLICT;

import com.ems.teachmate.consent.domain.exception.ConsentException;
import java.time.Instant;
import java.util.UUID;

public record GuardianConsent(
    UUID id,
    UUID batchId,
    UUID studentId,
    UUID guardianId,
    UUID guardianLinkId,
    UUID policyId,
    ProcessingPurpose purpose,
    Status status,
    Instant grantedAt,
    Instant expiresAt,
    Instant withdrawnAt,
    Instant disputedAt,
    Instant guardianEmailVerifiedAt,
    String relationshipAssertion) {

  public enum Status {
    ACTIVE,
    WITHDRAWN,
    DISPUTED,
    EXPIRED
  }

  public Status statusAt(Instant now) {
    return status == Status.ACTIVE && expiresAt != null && !now.isBefore(expiresAt)
        ? Status.EXPIRED
        : status;
  }

  public GuardianConsent withdraw(Instant now) {
    if (statusAt(now) != Status.ACTIVE) throw conflict();
    return transition(Status.WITHDRAWN, now, null);
  }

  public GuardianConsent dispute(Instant now) {
    if (status == Status.DISPUTED) throw conflict();
    return transition(Status.DISPUTED, withdrawnAt, now);
  }

  private GuardianConsent transition(Status next, Instant withdrawal, Instant dispute) {
    return new GuardianConsent(
        id,
        batchId,
        studentId,
        guardianId,
        guardianLinkId,
        policyId,
        purpose,
        next,
        grantedAt,
        expiresAt,
        withdrawal,
        dispute,
        guardianEmailVerifiedAt,
        relationshipAssertion);
  }

  private static ConsentException conflict() {
    return new ConsentException(
        CONSENT_STATE_CONFLICT, "Trạng thái đồng ý không cho phép thao tác này.");
  }
}
