package com.ems.teachmate.subscription.application.query;

import com.ems.teachmate.subscription.application.exception.InvalidPlanChangeQueryException;
import java.time.Instant;
import java.util.UUID;

public record PlanChangeCursor(Instant changedAt, UUID id) {
  public PlanChangeCursor {
    if (changedAt == null || id == null) {
      throw new InvalidPlanChangeQueryException("cursor", "Con trỏ phân trang không hợp lệ.");
    }
  }
}
