package com.ems.teachmate.organization.domain.exception;

public class InvitationNotFoundException extends RuntimeException {
  public InvitationNotFoundException() {
    super("Không tìm thấy lời mời hợp lệ.");
  }
}
