package com.ems.teachmate.identity.domain.exception;

public class LastPlatformAdminException extends RuntimeException {
  public LastPlatformAdminException() {
    super("Không thể khóa quản trị viên nền tảng cuối cùng.");
  }
}
