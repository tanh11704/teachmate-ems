package com.ems.teachmate.subscription.domain.model;

import com.ems.teachmate.subscription.domain.exception.InvalidSubscriptionDataException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

public record SubscriptionTransition(
    SubscriptionChangeType changeType,
    SubscriptionStatus fromStatus,
    SubscriptionStatus toStatus,
    String reason,
    Instant at) {
  public SubscriptionTransition {
    if (changeType == null || toStatus == null || at == null) {
      throw new IllegalArgumentException("Thông tin chuyển trạng thái không được để trống.");
    }
    if (reason == null || reason.isBlank() || reason.trim().length() > 500) {
      throw new InvalidSubscriptionDataException("reason", "Lý do phải có từ 1 đến 500 ký tự.");
    }
    reason = reason.trim();
    at = at.truncatedTo(ChronoUnit.MICROS);
  }
}
