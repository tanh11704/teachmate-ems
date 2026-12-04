package com.ems.teachmate.moderation.domain.exception;

public class ReportDuplicateException extends RuntimeException {
  public ReportDuplicateException() {
    super("Bạn đã báo cáo tài khoản này trong hồ sơ đang mở.");
  }
}
