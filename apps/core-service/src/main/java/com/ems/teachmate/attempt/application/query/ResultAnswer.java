package com.ems.teachmate.attempt.application.query;

import com.ems.teachmate.attempt.domain.model.AnswerValue;
import java.util.Map;

public record ResultAnswer(String choiceKey, Map<String, Boolean> statements, String text) {
  public static ResultAnswer from(AnswerValue answer) {
    return switch (answer) {
      case null -> null;
      case AnswerValue.ChoiceAnswer choice -> new ResultAnswer(choice.selectedKey(), null, null);
      case AnswerValue.TrueFalseAnswer truth -> new ResultAnswer(null, truth.statements(), null);
      case AnswerValue.ShortTextAnswer text -> new ResultAnswer(null, null, text.text());
    };
  }
}
