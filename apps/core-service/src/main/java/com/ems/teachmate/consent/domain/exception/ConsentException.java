package com.ems.teachmate.consent.domain.exception;

public class ConsentException extends RuntimeException {
  public enum Error {
    FORBIDDEN,
    CONSENT_NOT_FOUND,
    CONSENT_STATE_CONFLICT,
    CONSENT_POLICY_UNAVAILABLE,
    IDEMPOTENCY_KEY_REUSED,
    INVALID_REQUEST,
    VALIDATION_ERROR
  }

  private final Error error;
  private final String pointer;

  public ConsentException(Error error, String message) {
    this(error, null, message);
  }

  private ConsentException(Error error, String pointer, String message) {
    super(message);
    this.error = error;
    this.pointer = pointer;
  }

  public static ConsentException validation(String pointer, String message) {
    return new ConsentException(Error.VALIDATION_ERROR, pointer, message);
  }

  public Error error() {
    return error;
  }

  public String pointer() {
    return pointer;
  }
}
