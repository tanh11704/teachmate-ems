package com.ems.teachmate.curriculum.domain.exception;

public class CurriculumConflictException extends RuntimeException {
  private final CurriculumErrorCode errorCode;

  public CurriculumConflictException(CurriculumErrorCode errorCode) {
    super(errorCode.message());
    this.errorCode = errorCode;
  }

  public CurriculumErrorCode errorCode() {
    return errorCode;
  }
}
