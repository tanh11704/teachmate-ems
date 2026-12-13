package com.ems.teachmate.attempt.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import com.ems.teachmate.attempt.domain.model.AnswerValue;
import com.ems.teachmate.attempt.domain.model.AttemptItem;
import com.ems.teachmate.attempt.domain.model.AttemptScore;
import com.ems.teachmate.attempt.domain.model.GradingKey;
import com.ems.teachmate.attempt.domain.model.ItemOutcome;
import com.ems.teachmate.attempt.domain.model.ItemResult;
import com.ems.teachmate.attempt.domain.model.ScoringStatus;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class AutoGraderTests {
  private static final AttemptItem ITEM =
      new AttemptItem(1, UUID.randomUUID(), 1, BigDecimal.ONE, List.of());
  private static final GradingKey TRUE_FALSE =
      new GradingKey(
          QuestionType.TRUE_FALSE,
          null,
          Map.of("A", true, "B", false, "C", true, "D", false),
          null,
          null);

  @ParameterizedTest
  @CsvSource({
    "0,0.00,INCORRECT",
    "1,0.10,PARTIALLY_CORRECT",
    "2,0.25,PARTIALLY_CORRECT",
    "3,0.50,PARTIALLY_CORRECT",
    "4,1.00,CORRECT"
  })
  void scoresTrueFalseLadder(int correctCount, String expected, ItemOutcome outcome) {
    List<String> keys = List.of("A", "B", "C", "D");
    Map<String, Boolean> statements = new HashMap<>();
    for (int i = 0; i < keys.size(); i++) {
      String key = keys.get(i);
      boolean truth = TRUE_FALSE.statementTruth().get(key);
      statements.put(key, i < correctCount ? truth : !truth);
    }
    ItemResult result =
        AutoGrader.grade(ITEM, TRUE_FALSE, new AnswerValue.TrueFalseAnswer(statements));
    assertThat(result.score()).isEqualTo(new BigDecimal(expected));
    assertThat(result.outcome()).isEqualTo(outcome);
  }

  @Test
  void ignoresMissingOrUnknownStatementsAndRoundsHalfUp() {
    ItemResult partial =
        AutoGrader.grade(
            ITEM,
            TRUE_FALSE,
            new AnswerValue.TrueFalseAnswer(Map.of("A", true, "B", false, "E", false)));
    assertThat(partial.score()).isEqualTo(new BigDecimal("0.25"));
    assertThat(partial.outcome()).isEqualTo(ItemOutcome.PARTIALLY_CORRECT);
    ItemResult unanswered = AutoGrader.grade(ITEM, TRUE_FALSE, null);
    assertThat(unanswered.score()).isEqualByComparingTo("0");
    assertThat(unanswered.outcome()).isEqualTo(ItemOutcome.UNANSWERED);
    AttemptItem small = new AttemptItem(1, ITEM.questionId(), 1, new BigDecimal("0.01"), List.of());
    assertThat(
            AutoGrader.grade(
                    small,
                    TRUE_FALSE,
                    new AnswerValue.TrueFalseAnswer(Map.of("A", true, "B", false, "C", true)))
                .score())
        .isEqualTo(new BigDecimal("0.01"));
    assertThatIllegalArgumentException().isThrownBy(() -> AutoGrader.trueFalseFraction(-1));
    assertThatIllegalArgumentException().isThrownBy(() -> AutoGrader.trueFalseFraction(5));
  }

  @Test
  void scoresSingleChoiceAndTracksUnanswered() {
    GradingKey key = new GradingKey(QuestionType.MULTIPLE_CHOICE, "A", Map.of(), null, null);
    ItemResult correct = AutoGrader.grade(ITEM, key, new AnswerValue.ChoiceAnswer("A"));
    assertThat(correct.outcome()).isEqualTo(ItemOutcome.CORRECT);
    assertThat(correct.score()).isEqualByComparingTo("1");
    ItemResult incorrect = AutoGrader.grade(ITEM, key, new AnswerValue.ChoiceAnswer("B"));
    assertThat(incorrect.outcome()).isEqualTo(ItemOutcome.INCORRECT);
    assertThat(incorrect.score()).isEqualByComparingTo("0");
    assertThat(AutoGrader.grade(ITEM, key, null).outcome()).isEqualTo(ItemOutcome.UNANSWERED);
  }

  @ParameterizedTest
  @CsvSource(
      value = {"' 1,50 '|1,5", "05|5", "-0|0"},
      delimiter = '|')
  void scoresCanonicalShortAnswerAndRetainsRaw(String input, String answer) {
    GradingKey key = new GradingKey(QuestionType.SHORT_ANSWER, null, Map.of(), answer, null);
    AnswerValue.ShortTextAnswer raw = new AnswerValue.ShortTextAnswer(input);
    ItemResult result = AutoGrader.grade(ITEM, key, raw);
    assertThat(result.rawAnswer()).isSameAs(raw);
    assertThat(result.normalizedAnswer()).isEqualTo(answer);
    assertThat(result.outcome()).isEqualTo(ItemOutcome.CORRECT);
  }

  @ParameterizedTest
  @ValueSource(strings = {"1,", "-", ","})
  void preservesAmbiguousShortDraftForManualReview(String draft) {
    GradingKey key = new GradingKey(QuestionType.SHORT_ANSWER, null, Map.of(), "1", null);
    ItemResult result = AutoGrader.grade(ITEM, key, new AnswerValue.ShortTextAnswer(draft));
    assertThat(result.outcome()).isEqualTo(ItemOutcome.PENDING_MANUAL_REVIEW);
    assertThat(result.score()).isNull();
    assertThat(result.normalizedAnswer()).isNull();
  }

  @Test
  void pendingEssayDefersFinalGradeAndKeepsItsMaximum() {
    GradingKey essay = new GradingKey(QuestionType.ESSAY, null, Map.of(), null, "Hướng dẫn");
    AttemptItem second = new AttemptItem(2, UUID.randomUUID(), 1, BigDecimal.ONE, List.of());
    ItemResult pending = AutoGrader.grade(second, essay, null);
    ItemResult answered =
        AutoGrader.grade(
            ITEM, TRUE_FALSE, new AnswerValue.TrueFalseAnswer(TRUE_FALSE.statementTruth()));
    Instant now = Instant.parse("2026-12-13T06:00:00Z");
    AttemptScore score = AttemptScore.of(UUID.randomUUID(), 1, now, List.of(answered, pending));
    assertThat(pending.outcome()).isEqualTo(ItemOutcome.PENDING_MANUAL_REVIEW);
    assertThat(pending.score()).isNull();
    assertThat(score.status()).isEqualTo(ScoringStatus.PENDING_MANUAL_REVIEW);
    assertThat(score.autoScore()).isEqualByComparingTo("1");
    assertThat(score.maxScore()).isEqualByComparingTo("2");
    assertThat(score.gradedAt()).isNull();
    assertThat(score.ruleset()).isEqualTo("AUTO_V1");
    assertThatIllegalArgumentException()
        .isThrownBy(
            () ->
                new AttemptScore(
                    score.attemptId(),
                    1,
                    score.ruleset(),
                    ScoringStatus.GRADED,
                    score.autoScore(),
                    score.maxScore(),
                    now,
                    now,
                    score.items()));
  }
}
