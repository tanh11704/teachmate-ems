package com.ems.teachmate.questionbank.domain.exception;

import java.util.List;

public class QuestionMetadataIncompleteException extends RuntimeException {
  private final List<String> missingFields;

  public QuestionMetadataIncompleteException(List<String> missingFields) {
    super("Câu hỏi chưa đủ metadata tối thiểu.");
    this.missingFields = List.copyOf(missingFields);
  }

  public List<String> missingFields() {
    return missingFields;
  }
}
