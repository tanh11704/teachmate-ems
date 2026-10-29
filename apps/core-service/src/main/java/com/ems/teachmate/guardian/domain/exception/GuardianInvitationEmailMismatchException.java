package com.ems.teachmate.guardian.domain.exception;

public class GuardianInvitationEmailMismatchException extends GuardianException {
  public GuardianInvitationEmailMismatchException() {
    super("Vui lòng đăng nhập bằng email phụ huynh đã nhận lời mời.");
  }
}
