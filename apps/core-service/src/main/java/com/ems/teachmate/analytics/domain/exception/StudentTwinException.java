package com.ems.teachmate.analytics.domain.exception;

public class StudentTwinException extends RuntimeException {
  private final StudentTwinError error;

  public StudentTwinException(StudentTwinError error) {
    super(error.name());
    this.error = error;
  }

  public StudentTwinError error() {
    return error;
  }
}
