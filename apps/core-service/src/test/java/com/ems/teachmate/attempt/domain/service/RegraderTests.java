package com.ems.teachmate.attempt.domain.service;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.attempt.domain.model.*;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RegraderTests {
  private final AttemptItem pinned =
      new AttemptItem(1, UUID.randomUUID(), 2, new BigDecimal("2.00"), List.of());

  @Test
  void regradesBothDirectionsUsingStoredAnswerAndKeepsPinnedVersion() {
    GradingKey original =
        new GradingKey(QuestionType.MULTIPLE_CHOICE, "A", Map.of(), null, null, 2);
    GradingKey corrected =
        new GradingKey(QuestionType.MULTIPLE_CHOICE, "C", Map.of(), null, null, 3);
    for (String choice : List.of("A", "C")) {
      AnswerValue answer = new AnswerValue.ChoiceAnswer(choice);
      ItemResult old = AutoGrader.grade(pinned, original, answer);
      ItemResult updated = Regrader.regrade(old, pinned, corrected);
      assertThat(updated.outcome()).isNotEqualTo(old.outcome());
      assertThat(updated.score()).isEqualByComparingTo(choice.equals("C") ? "2" : "0");
      assertThat(updated.rawAnswer()).isSameAs(answer);
      assertThat(updated.questionVersion()).isEqualTo(2);
      assertThat(updated.keyVersion()).isEqualTo(3);
    }
    ItemResult unanswered =
        Regrader.regrade(AutoGrader.grade(pinned, original, null), pinned, corrected);
    assertThat(unanswered.outcome()).isEqualTo(ItemOutcome.UNANSWERED);
    assertThat(unanswered.score()).isZero();
  }

  @Test
  void recalculatesPartialCreditAndNormalizesNewShortKey() {
    GradingKey oldTruth =
        new GradingKey(
            QuestionType.TRUE_FALSE,
            null,
            Map.of("A", false, "B", true, "C", true, "D", true),
            null,
            null,
            2);
    GradingKey newTruth =
        new GradingKey(
            QuestionType.TRUE_FALSE,
            null,
            Map.of("A", true, "B", true, "C", true, "D", true),
            null,
            null,
            3);
    ItemResult truth =
        AutoGrader.grade(
            pinned, oldTruth, new AnswerValue.TrueFalseAnswer(Map.of("A", true, "B", true)));
    assertThat(truth.score()).isEqualByComparingTo("0.20");
    ItemResult revised = Regrader.regrade(truth, pinned, newTruth);
    assertThat(revised.outcome()).isEqualTo(ItemOutcome.PARTIALLY_CORRECT);
    assertThat(revised.score()).isEqualByComparingTo("0.50");

    GradingKey oldShort = new GradingKey(QuestionType.SHORT_ANSWER, null, Map.of(), "1", null, 2);
    GradingKey newShort = new GradingKey(QuestionType.SHORT_ANSWER, null, Map.of(), "2,0", null, 3);
    ItemResult shortAnswer =
        AutoGrader.grade(pinned, oldShort, new AnswerValue.ShortTextAnswer("02"));
    ItemResult shortRevised = Regrader.regrade(shortAnswer, pinned, newShort);
    assertThat(shortRevised.normalizedAnswer()).isEqualTo("2");
    assertThat(shortRevised.outcome()).isEqualTo(ItemOutcome.CORRECT);
  }

  @Test
  void refusesToAutomaticallyRegradeEssay() {
    GradingKey essay = new GradingKey(QuestionType.ESSAY, null, Map.of(), null, "Hướng dẫn", 3);
    ItemResult old = AutoGrader.grade(pinned, essay, new AnswerValue.ShortTextAnswer("Bài viết"));
    assertThatThrownBy(() -> Regrader.regrade(old, pinned, essay))
        .isInstanceOfSatisfying(
            AttemptException.class,
            error -> assertThat(error.error()).isEqualTo(AttemptError.REGRADE_TYPE_UNSUPPORTED));
  }
}
