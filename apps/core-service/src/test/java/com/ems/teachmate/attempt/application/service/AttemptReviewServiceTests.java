package com.ems.teachmate.attempt.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import com.ems.teachmate.attempt.application.port.out.AttemptReviewStore;
import com.ems.teachmate.attempt.application.port.out.AttemptStore;
import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.AttemptItem;
import com.ems.teachmate.attempt.domain.model.AttemptReview;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class AttemptReviewServiceTests {
  private final Clock clock = mock(Clock.class);
  private final OwnedAttemptLoader owned = mock(OwnedAttemptLoader.class);
  private final AttemptStore attempts = mock(AttemptStore.class);
  private final AttemptReviewStore reviews = mock(AttemptReviewStore.class);
  private final Attempt attempt = mock(Attempt.class);
  private final UUID attemptId = UUID.randomUUID();
  private final TenantContext tenant =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "tm63-unit");
  private final AttemptReviewService service =
      new AttemptReviewService(owned, attempts, reviews, clock, studentId -> true);

  @Test
  void checksTheServerDeadlineAfterTakingTheLockAndBeforeWriting() {
    Instant now = Instant.parse("2026-12-11T01:00:00Z");
    when(owned.load(tenant, attemptId)).thenReturn(attempt);
    when(attempts.lockInProgress(attempt)).thenReturn(true);
    when(clock.instant()).thenReturn(now);
    when(attempt.expiredAt(now)).thenReturn(true);

    assertThatThrownBy(() -> service.setOpen(tenant, attemptId, true))
        .isInstanceOfSatisfying(
            AttemptException.class,
            failure -> assertThat(failure.error()).isEqualTo(AttemptError.ATTEMPT_NOT_IN_PROGRESS));
    InOrder order = inOrder(owned, attempts, clock, attempt);
    order.verify(owned).load(tenant, attemptId);
    order.verify(attempts).lockInProgress(attempt);
    order.verify(clock).instant();
    order.verify(attempt).expiredAt(now);
    verify(reviews, never()).setOpen(any(), anyBoolean());
  }

  @Test
  void aFlagMustReferToAnItemInTheOwnedAttemptSnapshot() {
    UUID questionId = UUID.randomUUID();
    AttemptItem item = mock(AttemptItem.class);
    when(item.questionId()).thenReturn(questionId);
    when(owned.load(tenant, attemptId)).thenReturn(attempt);
    when(attempts.lockInProgress(attempt)).thenReturn(true);
    when(clock.instant()).thenReturn(Instant.parse("2026-12-11T01:00:00Z"));
    when(attempts.items(attempt)).thenReturn(List.of(item));
    AttemptReview result = new AttemptReview(false, List.of(questionId));
    when(reviews.find(attempt)).thenReturn(result);

    assertThat(service.setFlag(tenant, attemptId, questionId, true)).isEqualTo(result);
    verify(reviews).setFlag(attempt, questionId, true);

    UUID absent = UUID.randomUUID();
    assertThatThrownBy(() -> service.setFlag(tenant, attemptId, absent, false))
        .isInstanceOfSatisfying(
            AttemptException.class,
            failure -> assertThat(failure.error()).isEqualTo(AttemptError.ATTEMPT_ITEM_NOT_FOUND));
    verify(reviews, never()).setFlag(attempt, absent, false);
  }
}
