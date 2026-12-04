package com.ems.teachmate.moderation.domain.exception;

public class InvalidModerationRequestException extends RuntimeException {
  private final String field;

  public InvalidModerationRequestException(String field, String message) {
    super(message);
    this.field = field;
  }

  public String field() {
    return field;
  }
}
