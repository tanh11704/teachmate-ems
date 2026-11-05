package com.ems.teachmate.guardian.domain.exception;

public class GuardianInvitationExpiredException extends GuardianException {
  public GuardianInvitationExpiredException() {
    super("Liên kết đã hết hạn. Vui lòng đề nghị gửi lại lời mời.");
  }
}
