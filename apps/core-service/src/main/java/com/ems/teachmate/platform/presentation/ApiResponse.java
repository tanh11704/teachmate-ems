package com.ems.teachmate.platform.presentation;

import java.time.Instant;

public record ApiResponse<T>(boolean success, String code, String message, T data, Meta meta) {
  public record Meta(Instant timestamp, String correlationId) {}
}
