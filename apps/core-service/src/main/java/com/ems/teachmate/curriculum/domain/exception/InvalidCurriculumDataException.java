package com.ems.teachmate.curriculum.domain.exception;

public class InvalidCurriculumDataException extends RuntimeException {
  private final CurriculumErrorCode errorCode;
  private final String field;

  public InvalidCurriculumDataException(CurriculumErrorCode errorCode, String field) {
    super(errorCode.message());
    this.errorCode = errorCode;
    this.field = field;
  }

  public CurriculumErrorCode errorCode() {
    return errorCode;
  }

  /** JSON Pointer of the offending request field, e.g. {@code /name}. */
  public String field() {
    return field;
  }
}
