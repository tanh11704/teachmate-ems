package com.ems.teachmate.guardian.domain.exception;

public class GuardianMailUnavailableException extends GuardianException {
  public GuardianMailUnavailableException() {
    super("Chưa thể gửi email xác nhận. Vui lòng thử lại sau.");
  }
}
