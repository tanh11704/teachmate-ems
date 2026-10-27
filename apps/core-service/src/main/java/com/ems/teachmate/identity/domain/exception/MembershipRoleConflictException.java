package com.ems.teachmate.identity.domain.exception;

public class MembershipRoleConflictException extends RuntimeException {
  public MembershipRoleConflictException() {
    super("Tài khoản đã có vai trò này trong workspace.");
  }
}
