package com.ems.teachmate.subscription.application;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.audit.domain.model.AuditAction;
import com.ems.teachmate.audit.domain.model.AuditEntry;
import com.ems.teachmate.audit.domain.model.AuditSource;
import com.ems.teachmate.audit.domain.model.AuditTarget;
import com.ems.teachmate.audit.infrastructure.persistence.jpa.mapper.AuditEntryPersistenceMapper;
import com.ems.teachmate.audit.infrastructure.persistence.jpa.repository.JpaAuditEntryRepository;
import com.ems.teachmate.subscription.application.command.*;
import com.ems.teachmate.subscription.application.exception.InvalidPlanChangeQueryException;
import com.ems.teachmate.subscription.application.port.in.PlanAdministrationUseCase;
import com.ems.teachmate.subscription.application.port.out.PlanChangeLog;
import com.ems.teachmate.subscription.application.port.out.PlanStore;
import com.ems.teachmate.subscription.application.query.*;
import com.ems.teachmate.subscription.domain.exception.PlanAudienceMismatchException;
import com.ems.teachmate.subscription.domain.exception.PlanVersionConflictException;
import com.ems.teachmate.subscription.domain.model.*;
import java.time.Instant;
import java.time.temporal.ChronoField;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest
class PlanAdministrationServiceTests {
  private static final UUID ACTOR = UUID.fromString("00000000-0000-4000-8000-000000000002");
  @Autowired PlanAdministrationUseCase service;
  @Autowired JdbcTemplate jdbc;
  @Autowired JpaAuditEntryRepository trail;
  @Autowired AuditEntryPersistenceMapper auditMapper;
  @Autowired tools.jackson.databind.ObjectMapper auditJson;
  @Autowired PlanStore store;
  @Autowired PlanChangeLog changes;

  @Test
  void summarizesCurrentLatestAndDefaultsIncludingNotYetEffectivePlans() {
    Plan plan = create();
    service.scheduleVersion(
        new SchedulePlanVersionCommand(
            plan.code(), 1, terms(20), Instant.now().plusSeconds(600), "Hẹn trước", ACTOR));
    PlanCode original = store.findDefault(SubscriberKind.PERSONAL).orElseThrow().code();
    try {
      store.assignDefault(
          SubscriberKind.PERSONAL, plan.id(), ACTOR, Instant.now().truncatedTo(ChronoUnit.MICROS));
      PlanSummaryView summary =
          service.summaries().stream()
              .filter(value -> value.code().equals(plan.code().value()))
              .findFirst()
              .orElseThrow();
      assertThat(summary.currentVersion()).isEqualTo(1);
      assertThat(summary.latestVersion()).isEqualTo(2);
      assertThat(summary.defaultFor()).containsExactly(SubscriberKind.PERSONAL);
      assertThat(summary.name()).isEqualTo(plan.name());
      assertThat(summary.audience()).isEqualTo(PlanAudience.TEACHER);
    } finally {
      store.assignDefault(
          SubscriberKind.PERSONAL,
          service.plan(original).id(),
          ACTOR,
          Instant.now().truncatedTo(ChronoUnit.MICROS));
    }
    Plan future =
        service.createPlan(
            new CreatePlanCommand(
                new PlanCode("TEST_" + UUID.randomUUID().toString().replace("-", "").toUpperCase()),
                "Gói hẹn trước",
                PlanAudience.TEACHER,
                terms(10),
                Instant.now().plusSeconds(600),
                "Hẹn",
                ACTOR));
    PlanSummaryView summary =
        service.summaries().stream()
            .filter(value -> value.code().equals(future.code().value()))
            .findFirst()
            .orElseThrow();
    assertThat(summary.currentVersion()).isNull();
    assertThat(summary.latestVersion()).isEqualTo(1);
    assertThat(summary.defaultFor()).isEmpty();
  }

  @Test
  void filtersAuditAndPagesTiedTimestampsWithoutDuplicatesOrGaps() {
    Plan plan = create();
    create();
    Instant tied = Instant.now().plusSeconds(1).truncatedTo(ChronoUnit.MICROS);
    for (int index = 0; index < 2; index++) {
      changes.record(
          plan.id(),
          ACTOR,
          PlanChangeType.DEFAULT_PLAN_CHANGED,
          Map.of("planCode", "TEST_BEFORE"),
          Map.of("planCode", plan.code().value()),
          tied);
    }
    List<UUID> expected =
        jdbc.queryForList(
            "SELECT id FROM subscription.plan_changes WHERE plan_id=? ORDER BY changed_at DESC, id DESC",
            UUID.class,
            plan.id());
    PlanChangePage first = service.changes(plan.code(), 2, null);
    assertThat(first.items())
        .hasSize(2)
        .allSatisfy(
            row -> {
              assertThat(row.planCode()).isEqualTo(plan.code().value());
              assertThat(row.actorAccountId()).isEqualTo(ACTOR);
              assertThat(row.changeType()).isEqualTo(PlanChangeType.DEFAULT_PLAN_CHANGED);
              assertThat(row.changedAt()).isEqualTo(tied);
              assertThat(row.previousValue()).containsEntry("planCode", "TEST_BEFORE");
              assertThat(row.newValue()).containsEntry("planCode", plan.code().value());
            });
    assertThat(first.nextCursor())
        .isEqualTo(new PlanChangeCursor(tied, first.items().getLast().id()));
    PlanChangePage second = service.changes(plan.code(), 2, first.nextCursor());
    assertThat(second.items()).hasSize(1);
    assertThat(second.items().getFirst().previousValue()).isNull();
    assertThat(second.items().getFirst().newValue()).containsEntry("code", plan.code().value());
    assertThat(second.nextCursor()).isNull();
    List<UUID> actual = new ArrayList<>(first.items().stream().map(PlanChangeView::id).toList());
    actual.addAll(second.items().stream().map(PlanChangeView::id).toList());
    assertThat(actual).containsExactlyElementsOf(expected).doesNotHaveDuplicates();
    assertThat(service.changes(null, 1, null).items()).hasSize(1);
    assertThat(service.changes(plan.code(), 100, null).items()).hasSize(3);
  }

  @Test
  void rejectsInvalidAuditLimitsAndReturnsEmptyPageForUnknownPlan() {
    for (int limit : List.of(0, 101)) {
      assertThatThrownBy(() -> service.changes(null, limit, null))
          .isInstanceOf(InvalidPlanChangeQueryException.class)
          .hasMessageContaining("1 đến 100");
    }
    assertThatThrownBy(() -> new PlanChangeCursor(null, UUID.randomUUID()))
        .isInstanceOf(InvalidPlanChangeQueryException.class);
    PlanChangePage empty =
        service.changes(
            new PlanCode("TEST_" + UUID.randomUUID().toString().replace("-", "").toUpperCase()),
            10,
            null);
    assertThat(empty.items()).isEmpty();
    assertThat(empty.nextCursor()).isNull();
  }

  @Test
  void createsAndSchedulesWithExactAuditAndRejectsReplay() {
    Plan plan = create();
    assertThat(plan.latestVersion().createdAt().getNano() % 1000).isZero();
    assertThat(count(plan)).isEqualTo(1);
    assertThat(text(plan, "change_type")).isEqualTo("PLAN_CREATED");
    assertThat(text(plan, "new_value->>'code'")).isEqualTo(plan.code().value());
    assertThat(text(plan, "new_value->'version'->>'version'")).isEqualTo("1");
    assertThat(text(plan, "previous_value::text")).isNull();
    assertThat(text(plan, "actor_account_id::text")).isEqualTo(ACTOR.toString());
    Instant future = Instant.now().plusSeconds(60).with(ChronoField.NANO_OF_SECOND, 123456789);
    SchedulePlanVersionCommand command =
        new SchedulePlanVersionCommand(plan.code(), 1, terms(20), future, "Nâng hạn mức", ACTOR);
    Plan updated = service.scheduleVersion(command);
    assertThat(updated.latestVersion().effectiveFrom())
        .isEqualTo(future.truncatedTo(ChronoUnit.MICROS));
    assertThat(count(plan)).isEqualTo(2);
    assertThat(text(plan, "previous_value->'terms'->'quotas'->'CLASSROOMS'->>'limit'"))
        .isEqualTo("10");
    assertThat(text(plan, "new_value->'version'->'terms'->'quotas'->'CLASSROOMS'->>'limit'"))
        .isEqualTo("20");
    assertThatThrownBy(() -> service.scheduleVersion(command))
        .isInstanceOf(PlanVersionConflictException.class);
    assertThat(count(plan)).isEqualTo(2);
    assertTrail(plan, PlanChangeType.PLAN_CREATED, "Khởi tạo");
    assertTrail(plan, PlanChangeType.PLAN_VERSION_SCHEDULED, "Nâng hạn mức");
    PlanCode original = store.findDefault(SubscriberKind.PERSONAL).orElseThrow().code();
    try {
      service.assignDefault(
          new AssignDefaultPlanCommand(SubscriberKind.PERSONAL, plan.code(), ACTOR));
      assertTrail(plan, PlanChangeType.DEFAULT_PLAN_CHANGED, null);
    } finally {
      store.assignDefault(
          SubscriberKind.PERSONAL,
          service.plan(original).id(),
          ACTOR,
          Instant.now().truncatedTo(ChronoUnit.MICROS));
    }
  }

  @Test
  void rejectsWrongDefaultAudienceWithoutMutationOrAudit() {
    Plan plan = create();
    Map<SubscriberKind, PlanCode> before = service.defaults();
    assertThatThrownBy(
            () ->
                service.assignDefault(
                    new AssignDefaultPlanCommand(SubscriberKind.ORGANIZATION, plan.code(), ACTOR)))
        .isInstanceOf(PlanAudienceMismatchException.class);
    assertThat(service.defaults()).isEqualTo(before);
    assertThat(count(plan)).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM platform.audit_trail WHERE target_id=?",
                Integer.class,
                plan.id().toString()))
        .isEqualTo(1);
  }

  @Test
  void auditFailureRollsBackVersionAndLeavesNoSuccessfulAudit() {
    Plan plan = create();
    jdbc.execute(
        "ALTER TABLE subscription.plan_changes ADD CONSTRAINT test_reject_plan_audit CHECK (plan_id <> '"
            + plan.id()
            + "'::uuid) NOT VALID");
    try {
      SchedulePlanVersionCommand command =
          new SchedulePlanVersionCommand(
              plan.code(), 1, terms(20), Instant.now().plusSeconds(60), "Kiểm thử rollback", ACTOR);
      assertThatThrownBy(() -> service.scheduleVersion(command))
          .isInstanceOf(DataAccessException.class);
      assertThat(service.plan(plan.code()).versions()).hasSize(1);
      assertThat(count(plan)).isEqualTo(1);
    } finally {
      jdbc.execute("ALTER TABLE subscription.plan_changes DROP CONSTRAINT test_reject_plan_audit");
    }
  }

  private Plan create() {
    PlanCode code =
        new PlanCode("TEST_" + UUID.randomUUID().toString().replace("-", "").toUpperCase());
    return service.createPlan(
        new CreatePlanCommand(
            code, "Gói kiểm thử", PlanAudience.TEACHER, terms(10), null, "Khởi tạo", ACTOR));
  }

  private PlanTerms terms(int classrooms) {
    return new PlanTerms(
        Set.of(FeatureCode.QUESTION_IMPORT),
        Map.of(
            QuotaCode.ACTIVE_STUDENTS,
            QuotaLimit.of(500),
            QuotaCode.CLASSROOMS,
            QuotaLimit.of(classrooms),
            QuotaCode.TEACHER_SEATS,
            QuotaLimit.unbounded()));
  }

  private int count(Plan plan) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM subscription.plan_changes WHERE plan_id=?", Integer.class, plan.id());
  }

  private String text(Plan plan, String expression) {
    return jdbc.queryForObject(
        "SELECT "
            + expression
            + " FROM subscription.plan_changes WHERE plan_id=? ORDER BY changed_at DESC, id DESC LIMIT 1",
        String.class,
        plan.id());
  }

  private void assertTrail(Plan plan, PlanChangeType type, String reason) {
    PlanChangeView legacy =
        service.changes(plan.code(), 20, null).items().stream()
            .filter(row -> row.changeType() == type)
            .findFirst()
            .orElseThrow();
    UUID id =
        jdbc.queryForObject(
            "SELECT id FROM platform.audit_trail WHERE target_id=? AND action=?",
            UUID.class,
            plan.id().toString(),
            type.name());
    AuditEntry entry = auditMapper.toDomain(trail.findById(id).orElseThrow(), auditJson);
    assertThat(entry.correlationId()).matches("sys-[0-9a-f-]{36}");
    assertThat(entry)
        .isEqualTo(
            new AuditEntry(
                entry.id(),
                legacy.changedAt(),
                AuditSource.PLAN,
                new AuditAction(type.name()),
                ACTOR,
                null,
                AuditTarget.of("PLAN", plan.id()),
                entry.correlationId(),
                reason,
                legacy.previousValue(),
                legacy.newValue()));
  }
}
