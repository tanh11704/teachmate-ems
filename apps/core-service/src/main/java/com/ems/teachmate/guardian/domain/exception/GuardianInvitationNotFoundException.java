package com.ems.teachmate.guardian.domain.exception;

public class GuardianInvitationNotFoundException extends GuardianException {
  public GuardianInvitationNotFoundException() {
    super("Không tìm thấy lời mời liên kết.");
  }
}
