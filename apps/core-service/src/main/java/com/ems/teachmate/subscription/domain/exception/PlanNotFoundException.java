package com.ems.teachmate.subscription.domain.exception;

public class PlanNotFoundException extends RuntimeException {
  public PlanNotFoundException() {
    super("Không tìm thấy gói dịch vụ.");
  }
}
