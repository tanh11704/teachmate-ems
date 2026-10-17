package com.ems.teachmate.assessment.presentation.exception;

import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;

public class InvalidAssessmentRequestException extends RuntimeException {
  private final AssessmentPolicyException violation;
  private final String field;

  public InvalidAssessmentRequestException(AssessmentPolicyException violation, String field) {
    super(violation.getMessage(), violation);
    this.violation = violation;
    this.field = field;
  }

  public AssessmentPolicyException violation() {
    return violation;
  }

  public String field() {
    return field;
  }
}
