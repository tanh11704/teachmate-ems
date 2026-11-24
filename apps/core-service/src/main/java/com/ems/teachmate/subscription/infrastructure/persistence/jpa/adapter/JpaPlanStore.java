package com.ems.teachmate.subscription.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.subscription.application.port.out.PlanStore;
import com.ems.teachmate.subscription.domain.exception.PlanCodeTakenException;
import com.ems.teachmate.subscription.domain.exception.PlanVersionConflictException;
import com.ems.teachmate.subscription.domain.model.*;
import com.ems.teachmate.subscription.infrastructure.persistence.jpa.entity.DefaultPlanEntity;
import com.ems.teachmate.subscription.infrastructure.persistence.jpa.entity.PlanEntity;
import com.ems.teachmate.subscription.infrastructure.persistence.jpa.mapper.PlanPersistenceMapper;
import com.ems.teachmate.subscription.infrastructure.persistence.jpa.repository.JpaDefaultPlanRepository;
import com.ems.teachmate.subscription.infrastructure.persistence.jpa.repository.JpaPlanRepository;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

@Component
public class JpaPlanStore implements PlanStore {
  private final JpaPlanRepository plans;
  private final JpaDefaultPlanRepository defaults;
  private final PlanPersistenceMapper mapper;

  public JpaPlanStore(
      JpaPlanRepository plans, JpaDefaultPlanRepository defaults, PlanPersistenceMapper mapper) {
    this.plans = plans;
    this.defaults = defaults;
    this.mapper = mapper;
  }

  @Override
  public Optional<Plan> findByCode(PlanCode code) {
    return plans.findByCode(code.value()).map(mapper::toDomain);
  }

  @Override
  public Optional<Plan> findById(UUID id) {
    return plans.findById(id).map(mapper::toDomain);
  }

  @Override
  public List<Plan> findAll() {
    return plans.findAll().stream().map(mapper::toDomain).toList();
  }

  @Override
  public void insertPlan(Plan plan) {
    save(mapper.toEntity(plan));
  }

  @Override
  public void appendVersion(UUID planId, PlanVersion version) {
    PlanEntity plan =
        plans
            .findById(planId)
            .orElseThrow(() -> new IllegalStateException("Không tìm thấy gói để lưu phiên bản."));
    plan.getVersions().add(mapper.toEntity(version, planId));
    save(plan);
  }

  private void save(PlanEntity entity) {
    try {
      plans.saveAndFlush(entity);
    } catch (DataIntegrityViolationException exception) {
      for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
        if (cause instanceof ConstraintViolationException violation) {
          if ("plans_code_key".equals(violation.getConstraintName()))
            throw new PlanCodeTakenException(exception);
          if ("plan_versions_plan_id_version_key".equals(violation.getConstraintName())
              || "plan_versions_plan_id_effective_from_key".equals(violation.getConstraintName()))
            throw new PlanVersionConflictException(exception);
        }
      }
      throw exception;
    }
  }

  @Override
  public Optional<Plan> findDefault(SubscriberKind kind) {
    return defaults.findById(kind.name()).flatMap(value -> findById(value.getPlanId()));
  }

  @Override
  public Map<SubscriberKind, PlanCode> defaults() {
    Map<SubscriberKind, PlanCode> result = new EnumMap<>(SubscriberKind.class);
    for (Object[] row : defaults.codes())
      result.put(SubscriberKind.valueOf((String) row[0]), new PlanCode((String) row[1]));
    return Map.copyOf(result);
  }

  @Override
  public void assignDefault(SubscriberKind kind, UUID planId, UUID actor, Instant at) {
    defaults.saveAndFlush(new DefaultPlanEntity(kind.name(), planId, actor, at));
  }
}
