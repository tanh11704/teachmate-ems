package com.ems.teachmate.organization.domain.exception;

public class MemberStateConflictException extends RuntimeException {
  public MemberStateConflictException() {
    super("Trạng thái thành viên không cho phép thao tác này.");
  }
}
