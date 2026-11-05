package com.ems.teachmate.organization.domain.exception;

public class InvitationEmailMismatchException extends RuntimeException {
  public InvitationEmailMismatchException() {
    super("Lời mời không dành cho email của tài khoản đang đăng nhập.");
  }
}
