package com.ems.teachmate.subscription.domain.exception;

public class EntitlementUnavailableException extends RuntimeException {
  public EntitlementUnavailableException() {
    super("Chưa thể xác định quyền dùng của không gian làm việc. Vui lòng thử lại sau.");
  }
}
