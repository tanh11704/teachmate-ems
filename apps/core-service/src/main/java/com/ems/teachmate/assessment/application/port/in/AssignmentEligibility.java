package com.ems.teachmate.assessment.application.port.in;

import java.time.Instant;
import java.util.UUID;

public interface AssignmentEligibility {
  enum Reason {
    ELIGIBLE,
    NOT_RECIPIENT,
    ENROLLMENT_INACTIVE
  }

  enum Window {
    UPCOMING,
    OPEN,
    CLOSED
  }

  record Eligibility(
      Reason reason,
      UUID workspaceId,
      UUID publicationId,
      Instant opensAt,
      Instant closesAt,
      Window window) {
    public boolean eligible() {
      return reason == Reason.ELIGIBLE;
    }
  }

  /**
   * Internal account-scoped lookup; this does not authorize a request tenant. TM-60/61 consumers
   * must reject access unless an eligible result's workspaceId equals tenant.tenantId() from the
   * authenticated request context. The caller must also derive studentId from the authenticated
   * account, never from an untrusted request parameter.
   */
  Eligibility check(UUID studentId, UUID assignmentId, Instant now);
}
