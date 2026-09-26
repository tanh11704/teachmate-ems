package com.ems.teachmate.organization.domain.exception;

public class InvitationExpiredException extends RuntimeException {
  public InvitationExpiredException() {
    super("Lời mời đã hết hạn. Vui lòng liên hệ người quản lý để được mời lại.");
  }
}
