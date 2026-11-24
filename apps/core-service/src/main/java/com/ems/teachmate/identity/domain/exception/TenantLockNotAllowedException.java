package com.ems.teachmate.identity.domain.exception;

public class TenantLockNotAllowedException extends RuntimeException {
  public TenantLockNotAllowedException() {
    super("Không thể khóa loại không gian làm việc này; hãy khóa tài khoản nếu cần.");
  }
}
