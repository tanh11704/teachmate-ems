package com.ems.teachmate.identity.domain.exception;

public class EmailVerificationRequiredException extends RuntimeException {
  public EmailVerificationRequiredException() {
    super("Vui lòng xác minh email trước khi liên kết Google.");
  }
}
