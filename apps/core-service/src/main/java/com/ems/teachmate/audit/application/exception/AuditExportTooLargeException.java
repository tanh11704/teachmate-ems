package com.ems.teachmate.audit.application.exception;

public class AuditExportTooLargeException extends RuntimeException {
  public AuditExportTooLargeException() {
    super("Kết quả vượt quá 10.000 dòng. Hãy thu hẹp khoảng thời gian hoặc điều kiện lọc.");
  }
}
