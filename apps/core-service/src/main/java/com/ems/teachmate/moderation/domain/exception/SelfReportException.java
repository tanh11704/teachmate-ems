package com.ems.teachmate.moderation.domain.exception;

public class SelfReportException extends RuntimeException {
  public SelfReportException() {
    super("Bạn không thể báo cáo tài khoản của chính mình.");
  }
}
