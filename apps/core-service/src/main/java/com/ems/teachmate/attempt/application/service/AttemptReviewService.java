package com.ems.teachmate.attempt.application.service;

import com.ems.teachmate.attempt.application.port.in.AttemptReviews;
import com.ems.teachmate.attempt.application.port.out.AttemptReviewStore;
import com.ems.teachmate.attempt.application.port.out.AttemptStore;
import com.ems.teachmate.attempt.application.port.out.ProcessingConsent;
import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.AttemptReview;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class AttemptReviewService implements AttemptReviews {
  private final OwnedAttemptLoader owned;
  private final AttemptStore attempts;
  private final AttemptReviewStore reviews;
  private final Clock clock;
  private final ProcessingConsent processingConsent;

  @Override
  public AttemptReview setOpen(TenantContext tenant, UUID attemptId, boolean open) {
    Attempt attempt = editable(tenant, attemptId);
    reviews.setOpen(attempt, open);
    return reviews.find(attempt);
  }

  @Override
  public AttemptReview setFlag(
      TenantContext tenant, UUID attemptId, UUID questionId, boolean flagged) {
    Attempt attempt = editable(tenant, attemptId);
    if (attempts.items(attempt).stream().noneMatch(item -> item.questionId().equals(questionId))) {
      throw new AttemptException(AttemptError.ATTEMPT_ITEM_NOT_FOUND);
    }
    reviews.setFlag(attempt, questionId, flagged);
    return reviews.find(attempt);
  }

  private Attempt editable(TenantContext tenant, UUID attemptId) {
    Attempt attempt = owned.load(tenant, attemptId);
    processingConsent.requireAllowed(tenant.accountId());
    if (!attempts.lockInProgress(attempt) || attempt.expiredAt(clock.instant())) {
      throw new AttemptException(AttemptError.ATTEMPT_NOT_IN_PROGRESS);
    }
    return attempt;
  }
}
