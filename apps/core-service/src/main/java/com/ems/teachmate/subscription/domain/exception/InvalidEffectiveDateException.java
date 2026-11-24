package com.ems.teachmate.subscription.domain.exception;

public class InvalidEffectiveDateException extends RuntimeException {
  public InvalidEffectiveDateException() {
    super("Ngày hiệu lực phải từ hiện tại và sau ngày hiệu lực của phiên bản mới nhất.");
  }
}
