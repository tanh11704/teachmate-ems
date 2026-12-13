package com.ems.teachmate.attempt.domain.service;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.attempt.domain.model.*;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AttemptScoreRegradeTests {
  private final Instant originalTime = Instant.parse("2026-12-13T06:00:00Z");
  private final Instant regradedAt = originalTime.plusSeconds(30);
  private final UUID question = UUID.randomUUID();
  private final ItemResult previous =
      new ItemResult(
          1,
          question,
          2,
          QuestionType.MULTIPLE_CHOICE,
          null,
          null,
          ItemOutcome.UNANSWERED,
          BigDecimal.ZERO,
          BigDecimal.ONE);
  private final ItemResult updated =
      new ItemResult(
          1,
          question,
          2,
          QuestionType.MULTIPLE_CHOICE,
          new AnswerValue.ChoiceAnswer("C"),
          null,
          ItemOutcome.CORRECT,
          BigDecimal.ONE,
          BigDecimal.ONE,
          3);

  @Test
  void appendsNextVersionAndKeepsGradedAt() {
    AttemptScore old = AttemptScore.of(UUID.randomUUID(), 1, originalTime, List.of(previous));
    AttemptScore revised = AttemptScore.regraded(old, List.of(updated), regradedAt);
    assertThat(revised.scoreVersion()).isEqualTo(2);
    assertThat(revised.gradedAt()).isEqualTo(originalTime);
    assertThat(revised.scoredAt()).isEqualTo(regradedAt);
    assertThat(revised.autoScore()).isEqualByComparingTo("1");
    assertThat(revised.maxScore()).isEqualByComparingTo("1");
  }

  @Test
  void keepsPendingEssayAndRejectsOlderKeyVersions() {
    ItemResult essay =
        new ItemResult(
            2,
            UUID.randomUUID(),
            2,
            QuestionType.ESSAY,
            null,
            null,
            ItemOutcome.PENDING_MANUAL_REVIEW,
            null,
            BigDecimal.TWO);
    AttemptScore old =
        AttemptScore.of(UUID.randomUUID(), 8, originalTime, List.of(previous, essay));
    AttemptScore revised = AttemptScore.regraded(old, List.of(updated, essay), regradedAt);
    assertThat(revised.status()).isEqualTo(ScoringStatus.PENDING_MANUAL_REVIEW);
    assertThat(revised.gradedAt()).isNull();
    assertThat(revised.scoreVersion()).isEqualTo(9);
    assertThat(revised.maxScore()).isEqualByComparingTo("3");
    assertThatThrownBy(
            () ->
                new ItemResult(
                    1,
                    question,
                    2,
                    QuestionType.MULTIPLE_CHOICE,
                    null,
                    null,
                    ItemOutcome.UNANSWERED,
                    BigDecimal.ZERO,
                    BigDecimal.ONE,
                    1))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
