package com.ems.teachmate.identity.domain.exception;

public class PlatformAdminAccessDeniedException extends RuntimeException {
  public PlatformAdminAccessDeniedException() {
    super("Bạn không có quyền quản trị nền tảng.");
  }
}
