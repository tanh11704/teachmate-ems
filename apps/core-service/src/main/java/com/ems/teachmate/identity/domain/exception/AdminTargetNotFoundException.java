package com.ems.teachmate.identity.domain.exception;

public class AdminTargetNotFoundException extends RuntimeException {
  public AdminTargetNotFoundException() {
    super("Không tìm thấy tài khoản hoặc không gian làm việc.");
  }
}
