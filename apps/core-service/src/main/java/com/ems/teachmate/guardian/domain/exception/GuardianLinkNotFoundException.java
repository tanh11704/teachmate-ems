package com.ems.teachmate.guardian.domain.exception;

public class GuardianLinkNotFoundException extends GuardianException {
  public GuardianLinkNotFoundException() {
    super("Không tìm thấy liên kết học sinh.");
  }
}
