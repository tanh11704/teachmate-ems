package com.ems.teachmate.featureflag.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.featureflag.application.port.out.FeatureFlagChangeLog;
import com.ems.teachmate.featureflag.application.query.*;
import com.ems.teachmate.featureflag.domain.model.FeatureFlagChangeType;
import com.ems.teachmate.featureflag.domain.model.FlagEnvironment;
import com.ems.teachmate.featureflag.domain.model.FlagKey;
import com.ems.teachmate.featureflag.infrastructure.persistence.jpa.entity.FlagChangeEntity;
import com.ems.teachmate.featureflag.infrastructure.persistence.jpa.mapper.FeatureFlagPersistenceMapper;
import com.ems.teachmate.featureflag.infrastructure.persistence.jpa.repository.JpaFlagChangeRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

@Repository
public class JpaFlagChangeLog implements FeatureFlagChangeLog {
  private final JpaFlagChangeRepository repository;
  private final ObjectMapper json;
  private final FeatureFlagPersistenceMapper mapper;

  public JpaFlagChangeLog(
      JpaFlagChangeRepository repository, ObjectMapper json, FeatureFlagPersistenceMapper mapper) {
    this.repository = repository;
    this.json = json;
    this.mapper = mapper;
  }

  @Override
  public FlagChangePage find(FlagKey flagKey, int limit, FlagChangeCursor cursor) {
    List<JpaFlagChangeRepository.ChangeRow> rows =
        repository.findPage(
            flagKey == null ? null : flagKey.value(),
            cursor == null ? null : cursor.changedAt(),
            cursor == null ? null : cursor.id(),
            PageRequest.of(0, limit + 1));
    List<FlagChangeView> items =
        rows.stream()
            .limit(limit)
            .map(row -> mapper.toView(row.getChange(), row.getFlagKey(), json))
            .toList();
    FlagChangeView last = items.isEmpty() ? null : items.getLast();
    return new FlagChangePage(
        items, rows.size() > limit ? new FlagChangeCursor(last.changedAt(), last.id()) : null);
  }

  @Override
  public void record(
      UUID flagId,
      UUID actor,
      FeatureFlagChangeType changeType,
      FlagEnvironment environment,
      UUID tenantId,
      Map<String, Object> previousValue,
      Map<String, Object> newValue,
      String reason,
      Instant at) {
    repository.saveAndFlush(
        new FlagChangeEntity(
            UUID.randomUUID(),
            actor,
            changeType,
            flagId,
            environment,
            tenantId,
            previousValue == null ? null : json.writeValueAsString(previousValue),
            json.writeValueAsString(newValue),
            reason,
            at));
  }
}
