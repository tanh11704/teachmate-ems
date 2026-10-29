package com.ems.teachmate.guardian.domain.exception;

public class GuardianLinkAlreadyActiveException extends GuardianException {
  public GuardianLinkAlreadyActiveException() {
    super("Tài khoản phụ huynh đã được liên kết với học sinh.");
  }
}
