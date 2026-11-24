package com.ems.teachmate.questionbank.domain.exception;

import java.util.List;

public class InvalidQuestionConceptSelectionException extends RuntimeException {
  private final List<String> fields;

  public InvalidQuestionConceptSelectionException(List<String> fields) {
    super("Có concept không thể gắn cho câu hỏi này.");
    this.fields = List.copyOf(fields);
  }

  /** JSON Pointers of the offending request fields, e.g. {@code /conceptIds/1}. */
  public List<String> fields() {
    return fields;
  }
}
