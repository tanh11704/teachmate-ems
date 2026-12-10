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
   * Internal account-scoped lookup for explicit recipients with current enrollment. The caller
   * checks the request membership and derives studentId from the authenticated account. The
   * returned workspace belongs to the assignment and may differ from the request tenant.
   */
  Eligibility check(UUID studentId, UUID assignmentId, Instant now);
}
