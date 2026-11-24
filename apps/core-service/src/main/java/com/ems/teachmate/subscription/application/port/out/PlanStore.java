package com.ems.teachmate.subscription.application.port.out;

import com.ems.teachmate.subscription.domain.model.Plan;
import com.ems.teachmate.subscription.domain.model.PlanCode;
import com.ems.teachmate.subscription.domain.model.PlanVersion;
import com.ems.teachmate.subscription.domain.model.SubscriberKind;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface PlanStore {
  Optional<Plan> findByCode(PlanCode code);

  Optional<Plan> findById(UUID id);

  List<Plan> findAll();

  void insertPlan(Plan plan);

  void appendVersion(UUID planId, PlanVersion version);

  Optional<Plan> findDefault(SubscriberKind kind);

  Map<SubscriberKind, PlanCode> defaults();

  void assignDefault(SubscriberKind kind, UUID planId, UUID actor, Instant at);
}
