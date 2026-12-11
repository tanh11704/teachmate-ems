package com.ems.teachmate.attempt.domain.service;

import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.attempt.domain.model.AnswerValue;
import com.ems.teachmate.attempt.domain.model.AnswerValue.ChoiceAnswer;
import com.ems.teachmate.attempt.domain.model.AnswerValue.ShortTextAnswer;
import com.ems.teachmate.attempt.domain.model.AnswerValue.TrueFalseAnswer;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public final class AnswerRules {
  private static final Pattern SHORT_DRAFT = Pattern.compile("^-?[0-9]*(,[0-9]*)?$");

  private AnswerRules() {}

  public static AnswerValue validate(
      QuestionType type,
      List<String> optionKeys,
      Integer shortAnswerMaxLength,
      String selectedKey,
      Map<String, Boolean> statements,
      String text) {
    requireSupported(type);
    if (type != QuestionType.MULTIPLE_CHOICE && selectedKey != null) throw invalid("/selectedKey");
    if (type != QuestionType.TRUE_FALSE && statements != null) throw invalid("/statements");
    if (type != QuestionType.SHORT_ANSWER && text != null) throw invalid("/text");
    return switch (type) {
      case MULTIPLE_CHOICE -> {
        if (selectedKey == null || !optionKeys.contains(selectedKey)) throw invalid("/selectedKey");
        yield new ChoiceAnswer(selectedKey);
      }
      case TRUE_FALSE -> {
        if (statements == null
            || statements.isEmpty()
            || statements.entrySet().stream()
                .anyMatch(
                    entry -> entry.getValue() == null || !optionKeys.contains(entry.getKey()))) {
          throw invalid("/statements");
        }
        yield new TrueFalseAnswer(statements);
      }
      case SHORT_ANSWER -> {
        String draft = text == null ? "" : text.trim();
        if (draft.isEmpty()
            || shortAnswerMaxLength == null
            || draft.length() > shortAnswerMaxLength
            || !SHORT_DRAFT.matcher(draft).matches()) throw invalid("/text");
        yield new ShortTextAnswer(draft);
      }
      case ESSAY -> throw new AttemptException(AttemptError.ANSWER_TYPE_UNSUPPORTED);
    };
  }

  public static void requireSupported(QuestionType type) {
    if (type == QuestionType.ESSAY)
      throw new AttemptException(AttemptError.ANSWER_TYPE_UNSUPPORTED);
  }

  private static AttemptException invalid(String field) {
    return new AttemptException(AttemptError.ANSWER_INVALID, field);
  }
}
