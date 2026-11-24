package com.ems.teachmate.subscription.domain.exception;

public class PlanVersionConflictException extends RuntimeException {
  public PlanVersionConflictException() {
    this(null);
  }

  public PlanVersionConflictException(Throwable cause) {
    super("Phiên bản hoặc ngày hiệu lực đã được sử dụng. Vui lòng tải lại gói.", cause);
  }
}
