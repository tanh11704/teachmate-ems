package com.ems.teachmate.subscription.domain.exception;

public class InvoiceTransitionException extends RuntimeException {
  public InvoiceTransitionException() {
    super("Chỉ có thể ghi nhận thanh toán hoặc hủy hóa đơn đang chờ.");
  }
}
