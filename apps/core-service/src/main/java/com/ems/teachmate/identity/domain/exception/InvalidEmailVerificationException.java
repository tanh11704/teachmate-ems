package com.ems.teachmate.identity.domain.exception;

public class InvalidEmailVerificationException extends RuntimeException {
  public InvalidEmailVerificationException() {
    super("Liên kết xác minh không hợp lệ.");
  }
}
