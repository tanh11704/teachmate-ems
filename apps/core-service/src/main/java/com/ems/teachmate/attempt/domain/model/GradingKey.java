package com.ems.teachmate.attempt.domain.model;

import com.ems.teachmate.questionbank.domain.model.QuestionType;
import java.util.Map;

public record GradingKey(
    QuestionType type,
    String correctChoiceKey,
    Map<String, Boolean> statementTruth,
    String shortAnswer,
    String gradingGuide) {
  public GradingKey {
    statementTruth = Map.copyOf(statementTruth);
  }

  public AnswerValue correctAnswer() {
    return switch (type) {
      case MULTIPLE_CHOICE -> new AnswerValue.ChoiceAnswer(correctChoiceKey);
      case TRUE_FALSE -> new AnswerValue.TrueFalseAnswer(statementTruth);
      case SHORT_ANSWER -> new AnswerValue.ShortTextAnswer(shortAnswer);
      case ESSAY -> null;
    };
  }
}
