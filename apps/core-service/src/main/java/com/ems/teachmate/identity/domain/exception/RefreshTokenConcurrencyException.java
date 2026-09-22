package com.ems.teachmate.identity.domain.exception;

public class RefreshTokenConcurrencyException extends RuntimeException {
  public RefreshTokenConcurrencyException() {
    super("Phiên đăng nhập vừa được xử lý bởi một yêu cầu khác.");
  }
}
