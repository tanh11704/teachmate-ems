package com.ems.teachmate.subscription.application.service;

import com.ems.teachmate.subscription.application.command.*;
import com.ems.teachmate.subscription.application.exception.InvalidPlanChangeQueryException;
import com.ems.teachmate.subscription.application.port.in.PlanAdministrationUseCase;
import com.ems.teachmate.subscription.application.port.out.PlanChangeLog;
import com.ems.teachmate.subscription.application.port.out.PlanStore;
import com.ems.teachmate.subscription.application.query.*;
import com.ems.teachmate.subscription.domain.exception.PlanNotFoundException;
import com.ems.teachmate.subscription.domain.model.*;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class PlanAdministrationService implements PlanAdministrationUseCase {
  private final PlanStore store;
  private final PlanChangeLog changes;
  private final Clock clock;

  public PlanAdministrationService(PlanStore store, PlanChangeLog changes, Clock clock) {
    this.store = store;
    this.changes = changes;
    this.clock = clock;
  }

  @Override
  @Transactional(readOnly = true)
  public List<PlanSummaryView> summaries() {
    Instant now = micros(clock.instant());
    Map<SubscriberKind, PlanCode> defaults = store.defaults();
    return store.findAll().stream()
        .map(
            plan ->
                new PlanSummaryView(
                    plan.code().value(),
                    plan.name(),
                    plan.audience(),
                    plan.effectiveVersionAt(now).map(PlanVersion::version).orElse(null),
                    plan.latestVersion().version(),
                    defaults.entrySet().stream()
                        .filter(entry -> entry.getValue().equals(plan.code()))
                        .map(Map.Entry::getKey)
                        .collect(Collectors.toSet())))
        .toList();
  }

  @Override
  @Transactional(readOnly = true)
  public PlanChangePage changes(PlanCode planCode, int limit, PlanChangeCursor cursor) {
    if (limit < 1 || limit > 100) {
      throw new InvalidPlanChangeQueryException("limit", "Số lượng bản ghi phải từ 1 đến 100.");
    }
    return changes.find(planCode, limit, cursor);
  }

  @Override
  @Transactional(readOnly = true)
  public List<Plan> plans() {
    return store.findAll();
  }

  @Override
  @Transactional(readOnly = true)
  public Plan plan(PlanCode code) {
    return store.findByCode(code).orElseThrow(PlanNotFoundException::new);
  }

  @Override
  @Transactional(readOnly = true)
  public Map<SubscriberKind, PlanCode> defaults() {
    return store.defaults();
  }

  @Override
  public Plan createPlan(CreatePlanCommand command) {
    Instant now = micros(clock.instant());
    Plan plan =
        Plan.create(
            UUID.randomUUID(),
            command.code(),
            command.name(),
            command.audience(),
            command.terms(),
            micros(command.effectiveFrom()),
            command.changeNote(),
            command.actor(),
            now);
    store.insertPlan(plan);
    changes.record(
        plan.id(),
        command.actor(),
        PlanChangeType.PLAN_CREATED,
        null,
        Map.ofEntries(
            Map.entry("id", plan.id()),
            Map.entry("code", plan.code().value()),
            Map.entry("name", plan.name()),
            Map.entry("audience", plan.audience().name()),
            Map.entry("version", plan.latestVersion())),
        now);
    return plan;
  }

  @Override
  public Plan scheduleVersion(SchedulePlanVersionCommand command) {
    Plan plan = plan(command.planCode());
    PlanTerms previous = plan.latestVersion().terms();
    Instant now = micros(clock.instant());
    PlanVersion next =
        plan.scheduleVersion(
            UUID.randomUUID(),
            command.expectedLatestVersion(),
            command.terms(),
            micros(command.effectiveFrom()),
            command.changeNote(),
            command.actor(),
            now);
    store.appendVersion(plan.id(), next);
    changes.record(
        plan.id(),
        command.actor(),
        PlanChangeType.PLAN_VERSION_SCHEDULED,
        Map.of("terms", previous),
        Map.of("version", next),
        now);
    return plan;
  }

  @Override
  public void assignDefault(AssignDefaultPlanCommand command) {
    Plan plan = plan(command.planCode());
    plan.audience().requireAppliesTo(command.subscriberKind());
    Map<String, Object> previous =
        store
            .findDefault(command.subscriberKind())
            .map(value -> Map.<String, Object>of("planCode", value.code().value()))
            .orElse(null);
    Instant now = micros(clock.instant());
    store.assignDefault(command.subscriberKind(), plan.id(), command.actor(), now);
    changes.record(
        plan.id(),
        command.actor(),
        PlanChangeType.DEFAULT_PLAN_CHANGED,
        previous,
        Map.of("planCode", plan.code().value()),
        now);
  }

  private Instant micros(Instant value) {
    return value == null ? null : value.truncatedTo(ChronoUnit.MICROS);
  }
}
