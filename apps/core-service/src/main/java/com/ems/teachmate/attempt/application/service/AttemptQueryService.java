package com.ems.teachmate.attempt.application.service;

import com.ems.teachmate.assessment.application.port.in.AttemptStartSource;
import com.ems.teachmate.assessment.application.port.in.AttemptStartSource.PublicationDetails;
import com.ems.teachmate.attempt.application.port.in.AttemptQueries;
import com.ems.teachmate.attempt.application.port.out.AttemptAnswerStore;
import com.ems.teachmate.attempt.application.port.out.AttemptStore;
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
  private final OwnedAttemptLoader owned;
  private final AttemptStartSource source;
  private final AttemptStore store;
  private final AttemptAnswerStore answers;
  private final AttemptSnapshotReader snapshots;
  private final Clock clock;

  @Override
  @Transactional(readOnly = true)
  public AttemptView get(TenantContext tenant, UUID attemptId) {
    Attempt attempt = owned.load(tenant, attemptId);
    Instant now = clock.instant();
    PublicationDetails publication =
        source
            .publicationDetails(attempt.workspaceId(), attempt.publicationId())
            .orElseThrow(() -> new AttemptException(AttemptError.ATTEMPT_SNAPSHOT_UNAVAILABLE));
    return snapshots.view(
        attempt,
        publication.title(),
        publication.type(),
        store.items(attempt),
        answers.findAll(attempt),
        item -> snapshots.question(tenant, attempt, item.questionId(), item.questionVersion()),
        now);
  }
}
