package com.ems.teachmate.attempt.domain.service;

import com.ems.teachmate.attempt.domain.model.AnswerValue;
import com.ems.teachmate.attempt.domain.model.AttemptItem;
import com.ems.teachmate.attempt.domain.model.GradingKey;
import com.ems.teachmate.attempt.domain.model.ItemOutcome;
import com.ems.teachmate.attempt.domain.model.ItemResult;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class AutoGrader {
  private static final List<String> STATEMENTS = List.of("A", "B", "C", "D");
  private static final BigDecimal ZERO = new BigDecimal("0.00");

  private AutoGrader() {}

  public static ItemResult grade(AttemptItem item, GradingKey key, AnswerValue answer) {
    if (key.type() == QuestionType.ESSAY)
      return result(item, key, answer, null, ItemOutcome.PENDING_MANUAL_REVIEW, null);
    if (answer == null) return result(item, key, null, null, ItemOutcome.UNANSWERED, ZERO);
    return switch (answer) {
      case AnswerValue.ChoiceAnswer choice -> {
        boolean correct = Objects.equals(key.correctChoiceKey(), choice.selectedKey());
        yield result(
            item,
            key,
            answer,
            null,
            correct ? ItemOutcome.CORRECT : ItemOutcome.INCORRECT,
            correct ? item.points() : ZERO);
      }
      case AnswerValue.TrueFalseAnswer values -> gradeStatements(item, key, values);
      case AnswerValue.ShortTextAnswer text -> gradeShortAnswer(item, key, text);
    };
  }

  private static ItemResult gradeStatements(
      AttemptItem item, GradingKey key, AnswerValue.TrueFalseAnswer answer) {
    int correct = 0;
    for (String statement : STATEMENTS) {
      Boolean expected = key.statementTruth().get(statement);
      if (expected != null && expected.equals(answer.statements().get(statement))) correct++;
    }
    ItemOutcome outcome =
        switch (correct) {
          case 4 -> ItemOutcome.CORRECT;
          case 0 -> ItemOutcome.INCORRECT;
          default -> ItemOutcome.PARTIALLY_CORRECT;
        };
    return result(
        item,
        key,
        answer,
        null,
        outcome,
        item.points().multiply(trueFalseFraction(correct)).setScale(2, RoundingMode.HALF_UP));
  }

  static BigDecimal trueFalseFraction(int correctCount) {
    return switch (correctCount) {
      case 0 -> BigDecimal.ZERO;
      case 1 -> new BigDecimal("0.10");
      case 2 -> new BigDecimal("0.25");
      case 3 -> new BigDecimal("0.50");
      case 4 -> new BigDecimal("1.00");
      default -> throw new IllegalArgumentException("Invalid correct statement count");
    };
  }

  private static ItemResult gradeShortAnswer(
      AttemptItem item, GradingKey key, AnswerValue.ShortTextAnswer answer) {
    Optional<String> value = ShortAnswerNormalizer.normalize(answer.text());
    Optional<String> expected = ShortAnswerNormalizer.normalize(key.shortAnswer());
    if (value.isEmpty() || expected.isEmpty())
      return result(item, key, answer, value.orElse(null), ItemOutcome.PENDING_MANUAL_REVIEW, null);
    boolean correct = value.equals(expected);
    return result(
        item,
        key,
        answer,
        value.get(),
        correct ? ItemOutcome.CORRECT : ItemOutcome.INCORRECT,
        correct ? item.points() : ZERO);
  }

  private static ItemResult result(
      AttemptItem item,
      GradingKey key,
      AnswerValue answer,
      String normalized,
      ItemOutcome outcome,
      BigDecimal score) {
    return new ItemResult(
        item.position(),
        item.questionId(),
        item.questionVersion(),
        key.type(),
        answer,
        normalized,
        outcome,
        score,
        item.points(),
        key.version() == 0 ? item.questionVersion() : key.version());
  }
}
