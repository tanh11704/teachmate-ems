package com.ems.teachmate.subscription.application.port.out;

import com.ems.teachmate.subscription.application.query.PlanChangeCursor;
import com.ems.teachmate.subscription.application.query.PlanChangePage;
import com.ems.teachmate.subscription.domain.model.PlanChangeType;
import com.ems.teachmate.subscription.domain.model.PlanCode;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public interface PlanChangeLog {
  PlanChangePage find(PlanCode planCode, int limit, PlanChangeCursor cursor);

  void record(
      UUID planId,
      UUID actor,
      PlanChangeType changeType,
      Map<String, Object> previousValue,
      Map<String, Object> newValue,
      Instant at);
}
