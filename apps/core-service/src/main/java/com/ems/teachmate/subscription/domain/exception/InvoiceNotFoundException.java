package com.ems.teachmate.subscription.domain.exception;

public class InvoiceNotFoundException extends RuntimeException {
  public InvoiceNotFoundException() {
    super("Không tìm thấy hóa đơn đăng ký dịch vụ.");
  }
}
