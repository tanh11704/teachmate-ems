package com.ems.teachmate.guardian.domain.exception;

public class GuardianLinkStateConflictException extends GuardianException {
  public GuardianLinkStateConflictException() {
    super("Liên kết đã bị hủy.");
  }
}
