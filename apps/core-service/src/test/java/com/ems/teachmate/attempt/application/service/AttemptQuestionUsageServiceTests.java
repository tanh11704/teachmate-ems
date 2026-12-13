package com.ems.teachmate.attempt.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.ems.teachmate.attempt.application.port.out.AttemptQuestionUsageStore;
import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.questionbank.application.query.QuestionVersionRef;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AttemptQuestionUsageServiceTests {
  private final AttemptQuestionUsageStore store = mock(AttemptQuestionUsageStore.class);
  private final AttemptQuestionUsageService service = new AttemptQuestionUsageService(store);
  private final UUID workspace = UUID.randomUUID();
  private final UUID attempt = UUID.randomUUID();
  private final QuestionVersionRef version = new QuestionVersionRef(UUID.randomUUID(), 2);
  private final Instant occurredAt = Instant.parse("2026-12-12T09:30:00Z");

  @Test
  void passesTheVerifiedItemAndOriginalEventTimeToTheStore() {
    UUID event = UUID.randomUUID();
    when(store.snapshotVersions(workspace, attempt)).thenReturn(Optional.of(Set.of(version)));
    service.recordOpened(workspace, attempt, version, event, occurredAt);
    verify(store).insertOpened(workspace, attempt, version.questionId(), event, occurredAt);
  }

  @Test
  void rejectsAnAnsweredSetAtomicallyWhenOneVersionIsNotInTheSnapshot() {
    when(store.snapshotVersions(workspace, attempt)).thenReturn(Optional.of(Set.of(version)));
    QuestionVersionRef wrongVersion = new QuestionVersionRef(version.questionId(), 1);
    assertThatThrownBy(
            () ->
                service.recordAnswered(
                    workspace, attempt, Set.of(version, wrongVersion), occurredAt))
        .isInstanceOfSatisfying(
            AttemptException.class,
            error -> assertThat(error.error()).isEqualTo(AttemptError.ATTEMPT_ITEM_NOT_FOUND));
    verify(store).snapshotVersions(workspace, attempt);
    verifyNoMoreInteractions(store);
  }

  @Test
  void verifiesTheAttemptEvenWhenTheSubmittedAnswerSetIsEmpty() {
    when(store.snapshotVersions(workspace, attempt)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.recordAnswered(workspace, attempt, Set.of(), occurredAt))
        .isInstanceOfSatisfying(
            AttemptException.class,
            error -> assertThat(error.error()).isEqualTo(AttemptError.ATTEMPT_NOT_FOUND));
    verify(store).snapshotVersions(workspace, attempt);
    verifyNoMoreInteractions(store);
  }
}
