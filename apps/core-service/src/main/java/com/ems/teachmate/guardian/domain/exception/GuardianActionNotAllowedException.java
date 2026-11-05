package com.ems.teachmate.guardian.domain.exception;

public class GuardianActionNotAllowedException extends GuardianException {
  public GuardianActionNotAllowedException() {
    super("Bạn không có quyền thực hiện thao tác liên kết này.");
  }
}
