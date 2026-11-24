package com.ems.teachmate.identity.domain.exception;

public class AdminSelfLockException extends RuntimeException {
  public AdminSelfLockException() {
    super("Bạn không thể tự khóa tài khoản của mình.");
  }
}
