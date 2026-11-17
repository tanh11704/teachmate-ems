package com.ems.teachmate.subscription.application;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.subscription.application.command.*;
import com.ems.teachmate.subscription.application.port.in.PlanAdministrationUseCase;
import com.ems.teachmate.subscription.domain.exception.PlanAudienceMismatchException;
import com.ems.teachmate.subscription.domain.exception.PlanVersionConflictException;
import com.ems.teachmate.subscription.domain.model.*;
import java.time.Instant;
import java.time.temporal.ChronoField;
import java.time.temporal.ChronoUnit;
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
}
