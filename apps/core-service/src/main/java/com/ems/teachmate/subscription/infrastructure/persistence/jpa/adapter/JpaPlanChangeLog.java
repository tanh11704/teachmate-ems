package com.ems.teachmate.subscription.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.subscription.application.port.out.PlanChangeLog;
import com.ems.teachmate.subscription.domain.model.PlanChangeType;
import com.ems.teachmate.subscription.infrastructure.persistence.jpa.entity.PlanChangeEntity;
import com.ems.teachmate.subscription.infrastructure.persistence.jpa.repository.JpaPlanChangeRepository;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

@Repository
public class JpaPlanChangeLog implements PlanChangeLog {
  private final JpaPlanChangeRepository repository;
  private final ObjectMapper json;

  public JpaPlanChangeLog(JpaPlanChangeRepository repository, ObjectMapper json) {
    this.repository = repository;
    this.json = json;
  }

  @Override
  public void record(
      UUID planId,
      UUID actor,
      PlanChangeType changeType,
      Map<String, Object> previousValue,
      Map<String, Object> newValue,
      Instant at) {
    repository.saveAndFlush(
        new PlanChangeEntity(
            UUID.randomUUID(),
            actor,
            changeType,
            planId,
            previousValue == null ? null : json.writeValueAsString(previousValue),
            json.writeValueAsString(newValue),
            at));
  }
}
