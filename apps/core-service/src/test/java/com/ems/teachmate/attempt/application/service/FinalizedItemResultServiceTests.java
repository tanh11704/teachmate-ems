package com.ems.teachmate.attempt.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.ems.teachmate.attempt.application.port.out.AttemptScoreStore;
import com.ems.teachmate.attempt.application.port.out.AttemptScoreStore.PublicationItemRow;
import com.ems.teachmate.attempt.application.port.out.LearningAnalyticsConsent;
import com.ems.teachmate.attempt.application.query.FinalizedItemResult;
import com.ems.teachmate.attempt.domain.model.ItemOutcome;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class FinalizedItemResultServiceTests {
  private static final Instant SCORED_AT = Instant.parse("2026-12-13T08:00:00Z");
  private static final BigDecimal MAX_SCORE = new BigDecimal("2.00");
  private final UUID workspace = UUID.randomUUID();
  private final UUID assessment = UUID.randomUUID();
  private final UUID publication = UUID.randomUUID();
  private final UUID student = UUID.randomUUID();
  private final AttemptScoreStore scores = mock(AttemptScoreStore.class);
  private final LearningAnalyticsConsent consent = mock(LearningAnalyticsConsent.class);
  private final FinalizedItemResultService service =
      new FinalizedItemResultService(scores, consent);

  @ParameterizedTest
  @EnumSource(
      value = ItemOutcome.class,
      names = "PENDING_MANUAL_REVIEW",
      mode = EnumSource.Mode.EXCLUDE)
  void mapsScoredOutcomesWithoutCheckingIndividualConsentWhenEnforcementIsOff(ItemOutcome outcome) {
    BigDecimal score =
        switch (outcome) {
          case CORRECT -> MAX_SCORE;
          case PARTIALLY_CORRECT -> new BigDecimal("0.50");
          default -> BigDecimal.ZERO;
        };
    Map<String, Boolean> selections = new HashMap<>();
    selections.put("A", false);
    selections.put("B", null);
    Map<String, Boolean> statements = outcome == ItemOutcome.UNANSWERED ? Map.of() : selections;
    PublicationItemRow row =
        row(student, QuestionType.TRUE_FALSE, null, statements, outcome, score);

    Map<String, Boolean> expected =
        outcome == ItemOutcome.UNANSWERED ? Map.of() : Map.of("A", false);
    FinalizedItemResult result = read(row).getFirst();
    assertThat(result).isEqualTo(result(row, null, expected, true));
    assertThatThrownBy(() -> result.statements().put("C", true))
        .isInstanceOf(UnsupportedOperationException.class);
    assertThat(selections).containsEntry("B", null);
    verify(consent).enforcementActive();
    verify(consent, never()).allowed(any());
  }

  @Test
  void excludesPendingOrMissingScores() {
    PublicationItemRow pending =
        row(student, QuestionType.ESSAY, null, Map.of(), ItemOutcome.PENDING_MANUAL_REVIEW, null);
    PublicationItemRow pendingWithScore =
        row(
            student,
            QuestionType.SHORT_ANSWER,
            null,
            Map.of(),
            ItemOutcome.PENDING_MANUAL_REVIEW,
            BigDecimal.ZERO);
    PublicationItemRow missingScore =
        row(student, QuestionType.SHORT_ANSWER, null, Map.of(), ItemOutcome.CORRECT, null);

    assertThat(read(pending, pendingWithScore, missingScore))
        .containsExactly(
            result(pending, null, Map.of(), false),
            result(pendingWithScore, null, Map.of(), false),
            result(missingScore, null, Map.of(), false));
  }

  @Test
  void checksEachStudentOnceAndRedactsOnlyDisallowedSelections() {
    UUID allowedStudent = UUID.randomUUID();
    Map<String, Boolean> statements = Map.of("A", false);
    PublicationItemRow deniedChoice =
        row(student, QuestionType.MULTIPLE_CHOICE, "A", Map.of(), ItemOutcome.CORRECT, MAX_SCORE);
    PublicationItemRow allowedChoice =
        row(
            allowedStudent,
            QuestionType.MULTIPLE_CHOICE,
            "B",
            Map.of(),
            ItemOutcome.INCORRECT,
            BigDecimal.ZERO);
    PublicationItemRow deniedStatements =
        row(
            student,
            QuestionType.TRUE_FALSE,
            null,
            statements,
            ItemOutcome.INCORRECT,
            BigDecimal.ZERO);
    PublicationItemRow allowedStatements =
        row(
            allowedStudent,
            QuestionType.TRUE_FALSE,
            null,
            statements,
            ItemOutcome.INCORRECT,
            BigDecimal.ZERO);
    PublicationItemRow pending =
        row(
            allowedStudent,
            QuestionType.ESSAY,
            null,
            Map.of(),
            ItemOutcome.PENDING_MANUAL_REVIEW,
            null);
    when(consent.enforcementActive()).thenReturn(true);
    when(consent.allowed(student)).thenReturn(false);
    when(consent.allowed(allowedStudent)).thenReturn(true);

    assertThat(read(deniedChoice, allowedChoice, deniedStatements, allowedStatements, pending))
        .containsExactly(
            result(deniedChoice, null, Map.of(), false),
            result(allowedChoice, "B", Map.of(), true),
            result(deniedStatements, null, Map.of(), false),
            result(allowedStatements, null, statements, true),
            result(pending, null, Map.of(), false));
    verify(consent).enforcementActive();
    verify(consent).allowed(student);
    verify(consent).allowed(allowedStudent);
    verifyNoMoreInteractions(consent);
  }

  private List<FinalizedItemResult> read(PublicationItemRow... rows) {
    when(scores.latestItemResultsForPublication(workspace, assessment, publication))
        .thenReturn(List.of(rows));
    return service.findLatestForPublication(workspace, assessment, publication);
  }

  private static PublicationItemRow row(
      UUID studentId,
      QuestionType type,
      String choiceKey,
      Map<String, Boolean> statements,
      ItemOutcome outcome,
      BigDecimal score) {
    return new PublicationItemRow(
        UUID.randomUUID(),
        studentId,
        UUID.randomUUID(),
        3,
        type,
        choiceKey,
        statements,
        outcome,
        score,
        MAX_SCORE,
        2,
        SCORED_AT);
  }

  private static FinalizedItemResult result(
      PublicationItemRow row, String choiceKey, Map<String, Boolean> statements, boolean eligible) {
    return new FinalizedItemResult(
        row.attemptId(),
        row.questionId(),
        3,
        choiceKey,
        statements,
        row.outcome() == ItemOutcome.CORRECT,
        row.score(),
        MAX_SCORE,
        eligible,
        SCORED_AT,
        2);
  }
}
