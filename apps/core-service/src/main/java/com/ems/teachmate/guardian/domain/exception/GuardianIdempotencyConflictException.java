package com.ems.teachmate.guardian.domain.exception;

public class GuardianIdempotencyConflictException extends GuardianException {
  public GuardianIdempotencyConflictException() {
    super("Mã yêu cầu đã được dùng cho dữ liệu khác. Vui lòng thử lại với mã yêu cầu mới.");
  }
}
