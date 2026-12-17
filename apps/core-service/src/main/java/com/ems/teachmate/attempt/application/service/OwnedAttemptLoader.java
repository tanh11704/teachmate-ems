package com.ems.teachmate.attempt.application.service;

import com.ems.teachmate.assessment.application.port.in.AssignmentEligibility;
import com.ems.teachmate.assessment.application.port.in.AssignmentEligibility.Eligibility;
import com.ems.teachmate.attempt.application.port.out.AttemptStore;
import com.ems.teachmate.attempt.application.port.out.TakerAccess;
import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class OwnedAttemptLoader {
  private final TakerAccess access;
  private final AttemptStore store;
  private final AssignmentEligibility eligibility;
  private final Clock clock;

  Attempt load(TenantContext tenant, UUID attemptId) {
    return load(tenant, attemptId, clock.instant());
  }

  Attempt load(TenantContext tenant, UUID attemptId, Instant at) {
    if (!access.canTake(tenant)) throw new AttemptException(AttemptError.ASSESSMENT_ACCESS_DENIED);
    Attempt attempt =
        store
            .findOwned(tenant.accountId(), attemptId)
            .orElseThrow(() -> new AttemptException(AttemptError.ATTEMPT_NOT_FOUND));
    Eligibility assignment = eligibility.check(tenant.accountId(), attempt.assignmentId(), at);
    if (!assignment.eligible()
        || !attempt.workspaceId().equals(assignment.workspaceId())
        || !attempt.publicationId().equals(assignment.publicationId()))
      throw new AttemptException(AttemptError.ATTEMPT_NOT_FOUND);
    return attempt;
  }
}
