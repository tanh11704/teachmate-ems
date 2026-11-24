package com.ems.teachmate.subscription.domain.exception;

public class PlanAudienceMismatchException extends RuntimeException {
  public PlanAudienceMismatchException() {
    super("Đối tượng của gói không phù hợp với loại không gian làm việc.");
  }
}
