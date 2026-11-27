package com.ems.teachmate.platform.application.service;

public class IdempotencyException extends RuntimeException {
  private final boolean reused;

  public IdempotencyException(boolean reused) {
    super(
        reused
            ? "Idempotency-Key đã được sử dụng với dữ liệu khác."
            : "Idempotency-Key phải có từ 1 đến 255 ký tự.");
    this.reused = reused;
  }

  public boolean reused() {
    return reused;
  }
}
