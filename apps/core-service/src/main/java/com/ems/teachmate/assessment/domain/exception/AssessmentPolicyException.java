package com.ems.teachmate.assessment.domain.exception;

import java.util.List;

public class AssessmentPolicyException extends RuntimeException {
  private final AssessmentPolicyError error;
  private final String field;

  public AssessmentPolicyException(AssessmentPolicyError error, String field) {
    super(field == null ? error.name() : error.name() + " (" + field + ")");
    this.error = error;
    this.field = field;
  }

  public List<String> fields() {
    return field == null ? List.of() : List.of(field);
  }

  public AssessmentPolicyError error() {
    return error;
  }

  public String code() {
    return error.name();
  }

  public String field() {
    return field;
  }
}
