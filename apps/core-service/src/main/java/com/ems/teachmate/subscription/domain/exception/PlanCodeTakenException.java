package com.ems.teachmate.subscription.domain.exception;

public class PlanCodeTakenException extends RuntimeException {
  public PlanCodeTakenException(Throwable cause) {
    super("Mã gói đã được sử dụng.", cause);
  }
}
