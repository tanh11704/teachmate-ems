package com.ems.teachmate.identity.domain.exception;

public class InvalidRefreshTokenException extends RuntimeException {
  public InvalidRefreshTokenException() {
    super("Phiên đăng nhập đã hết hạn hoặc không còn hợp lệ.");
  }
}
