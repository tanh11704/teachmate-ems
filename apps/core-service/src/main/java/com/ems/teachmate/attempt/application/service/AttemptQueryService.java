package com.ems.teachmate.attempt.application.service;

import com.ems.teachmate.assessment.application.port.in.AssignmentEligibility;
import com.ems.teachmate.assessment.application.port.in.AssignmentEligibility.Eligibility;
import com.ems.teachmate.assessment.application.port.in.AttemptStartSource;
import com.ems.teachmate.assessment.application.port.in.AttemptStartSource.PublicationDetails;
import com.ems.teachmate.attempt.application.port.in.AttemptQueries;
import com.ems.teachmate.attempt.application.port.out.AttemptStore;
import com.ems.teachmate.attempt.application.port.out.TakerAccess;
import com.ems.teachmate.attempt.application.query.AttemptView;
import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AttemptQueryService implements AttemptQueries {
  private final TakerAccess access;
  private final AssignmentEligibility eligibility;
  private final AttemptStartSource source;
  private final AttemptStore store;
  private final AttemptSnapshotReader snapshots;
  private final Clock clock;

  @Override
  @Transactional(readOnly = true)
  public AttemptView get(TenantContext tenant, UUID attemptId) {
    if (!access.canTake(tenant)) throw new AttemptException(AttemptError.ASSESSMENT_ACCESS_DENIED);
    Attempt attempt =
        store
            .findOwned(tenant.accountId(), attemptId)
            .orElseThrow(() -> new AttemptException(AttemptError.ATTEMPT_NOT_FOUND));
    Instant now = clock.instant();
    Eligibility assignment = eligibility.check(tenant.accountId(), attempt.assignmentId(), now);
    if (!assignment.eligible()
        || !attempt.workspaceId().equals(assignment.workspaceId())
        || !attempt.publicationId().equals(assignment.publicationId()))
      throw new AttemptException(AttemptError.ATTEMPT_NOT_FOUND);
    PublicationDetails publication =
        source
            .publicationDetails(attempt.workspaceId(), attempt.publicationId())
            .orElseThrow(() -> new AttemptException(AttemptError.ATTEMPT_SNAPSHOT_UNAVAILABLE));
    return snapshots.view(
        attempt,
        publication.title(),
        publication.type(),
        store.items(attempt),
        item -> snapshots.question(tenant, attempt, item.questionId(), item.questionVersion()),
        now);
  }
}
