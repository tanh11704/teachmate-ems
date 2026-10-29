package com.ems.teachmate.guardian.domain.exception;

public class GuardianInvalidRequestException extends GuardianException {
  public GuardianInvalidRequestException() {
    super("Vui lòng kiểm tra mã yêu cầu.");
  }
}
