package com.ems.teachmate.organization.domain.exception;

public class InvitationUnavailableException extends RuntimeException {
  public InvitationUnavailableException() {
    super("Lời mời đã được sử dụng hoặc đã bị thu hồi.");
  }
}
