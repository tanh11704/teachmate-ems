package com.ems.teachmate.subscription.domain.exception;

public class InvalidSubscriptionDataException extends RuntimeException {
  private final String field;

  public InvalidSubscriptionDataException(String field, String message) {
    super(message);
    this.field = field;
  }

  public String field() {
    return field;
  }
}
