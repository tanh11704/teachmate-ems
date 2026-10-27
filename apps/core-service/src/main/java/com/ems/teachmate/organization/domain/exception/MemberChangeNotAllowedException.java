package com.ems.teachmate.organization.domain.exception;

public class MemberChangeNotAllowedException extends RuntimeException {
  public MemberChangeNotAllowedException() {
    super("Bạn không được phép thay đổi vai trò hoặc trạng thái của thành viên này.");
  }
}
