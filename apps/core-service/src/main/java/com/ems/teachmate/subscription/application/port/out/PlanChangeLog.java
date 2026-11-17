package com.ems.teachmate.subscription.application.port.out;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public interface PlanChangeLog {
  void record(
      UUID planId,
      UUID actor,
      String changeType,
      Map<String, Object> previousValue,
      Map<String, Object> newValue,
      Instant at);
}
