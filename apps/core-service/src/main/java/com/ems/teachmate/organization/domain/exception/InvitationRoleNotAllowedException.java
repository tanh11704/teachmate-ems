package com.ems.teachmate.organization.domain.exception;

public class InvitationRoleNotAllowedException extends RuntimeException {
  public InvitationRoleNotAllowedException() {
    super("Bạn không được phép mời thành viên với vai trò đã chọn.");
  }
}
