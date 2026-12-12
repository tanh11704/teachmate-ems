package com.ems.teachmate.platform.presentation;

import java.time.Instant;

public record ApiResponse<T>(boolean success, String code, String message, T data, Meta meta) {
  public static <T> ApiResponse<T> ok(T data, Meta meta) {
    return new ApiResponse<>(
        true, "REQUEST_SUCCEEDED", "Yêu cầu đã được xử lý thành công.", data, meta);
  }

  public record Meta(Instant timestamp, String correlationId) {}
}
