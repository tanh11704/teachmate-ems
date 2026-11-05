package com.ems.teachmate.guardian.domain.exception;

public class GuardianInvitationUnavailableException extends GuardianException {
  public GuardianInvitationUnavailableException() {
    super("Lời mời không còn khả dụng. Vui lòng đề nghị gửi lại lời mời.");
  }
}
