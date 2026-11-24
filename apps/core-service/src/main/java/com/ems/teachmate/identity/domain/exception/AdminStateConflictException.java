package com.ems.teachmate.identity.domain.exception;

public class AdminStateConflictException extends RuntimeException {
  public AdminStateConflictException() {
    super("Trạng thái đã thay đổi hoặc không cho phép thao tác này.");
  }
}
