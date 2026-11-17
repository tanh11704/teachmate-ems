package com.ems.teachmate.subscription.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.subscription.application.port.out.PlanChangeLog;
import com.ems.teachmate.subscription.application.query.*;
import com.ems.teachmate.subscription.domain.model.PlanChangeType;
import com.ems.teachmate.subscription.domain.model.PlanCode;
import com.ems.teachmate.subscription.infrastructure.persistence.jpa.entity.PlanChangeEntity;
import com.ems.teachmate.subscription.infrastructure.persistence.jpa.mapper.PlanPersistenceMapper;
import com.ems.teachmate.subscription.infrastructure.persistence.jpa.repository.JpaPlanChangeRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

@Repository
public class JpaPlanChangeLog implements PlanChangeLog {
  private final JpaPlanChangeRepository repository;
  private final ObjectMapper json;
  private final PlanPersistenceMapper mapper;

  public JpaPlanChangeLog(
      JpaPlanChangeRepository repository, ObjectMapper json, PlanPersistenceMapper mapper) {
    this.repository = repository;
    this.json = json;
    this.mapper = mapper;
  }

  @Override
  public PlanChangePage find(PlanCode planCode, int limit, PlanChangeCursor cursor) {
    List<JpaPlanChangeRepository.ChangeRow> rows =
        repository.findPage(
            planCode == null ? null : planCode.value(),
            cursor == null ? null : cursor.changedAt(),
            cursor == null ? null : cursor.id(),
            PageRequest.of(0, limit + 1));
    List<PlanChangeView> items =
        rows.stream()
            .limit(limit)
            .map(row -> mapper.toView(row.getChange(), row.getPlanCode(), json))
            .toList();
    PlanChangeView last = items.isEmpty() ? null : items.getLast();
    return new PlanChangePage(
        items, rows.size() > limit ? new PlanChangeCursor(last.changedAt(), last.id()) : null);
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
