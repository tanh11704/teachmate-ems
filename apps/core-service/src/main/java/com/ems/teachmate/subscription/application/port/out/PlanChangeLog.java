package com.ems.teachmate.subscription.application.port.out;

import com.ems.teachmate.subscription.domain.model.PlanChangeType;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public interface PlanChangeLog {
  void record(
      UUID planId,
      UUID actor,
      PlanChangeType changeType,
      Map<String, Object> previousValue,
      Map<String, Object> newValue,
      Instant at);
}
