package com.ems.teachmate.attempt.domain.model;

import java.util.Map;
import java.util.Objects;

public sealed interface AnswerValue
    permits AnswerValue.ChoiceAnswer, AnswerValue.TrueFalseAnswer, AnswerValue.ShortTextAnswer {

  record ChoiceAnswer(String selectedKey) implements AnswerValue {
    public ChoiceAnswer {
      Objects.requireNonNull(selectedKey);
    }
  }

  record TrueFalseAnswer(Map<String, Boolean> statements) implements AnswerValue {
    public TrueFalseAnswer {
      statements = Map.copyOf(statements);
      if (statements.isEmpty()) throw new IllegalArgumentException("An answer needs a statement");
    }
  }

  record ShortTextAnswer(String text) implements AnswerValue {
    public ShortTextAnswer {
      Objects.requireNonNull(text);
    }
  }
}
