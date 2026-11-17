package com.ems.teachmate.subscription.domain.exception;

public class InvalidPlanCodeException extends RuntimeException {
  public InvalidPlanCodeException() {
    super("Mã gói phải có 3–40 ký tự, bắt đầu bằng chữ hoa và chỉ gồm chữ hoa, số, dấu gạch dưới.");
  }
}
