package com.ems.teachmate.assessment.domain;

public class DiagnosticException extends RuntimeException {
  private final String code;

  public DiagnosticException(String code, String message) {
    super(message);
    this.code = code;
  }

  public String code() {
    return code;
  }
}
