package com.ems.teachmate.organization.domain.exception;

public class MemberNotFoundException extends RuntimeException {
  public MemberNotFoundException() {
    super("Không tìm thấy thành viên trong tổ chức này.");
  }
}
