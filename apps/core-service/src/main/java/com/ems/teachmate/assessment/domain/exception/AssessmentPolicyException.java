package com.ems.teachmate.assessment.domain.exception;

public class AssessmentPolicyException extends RuntimeException {
  private final AssessmentPolicyError error;
  private final String field;

  public AssessmentPolicyException(AssessmentPolicyError error, String field, String message) {
    super(message);
    this.error = error;
    this.field = field;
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
