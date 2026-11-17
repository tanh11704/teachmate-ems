package com.ems.teachmate.subscription.application.exception;

public class InvalidPlanChangeQueryException extends RuntimeException {
  private final String field;

  public InvalidPlanChangeQueryException(String field, String message) {
    super(message);
    this.field = field;
  }

  public String field() {
    return field;
  }
}
