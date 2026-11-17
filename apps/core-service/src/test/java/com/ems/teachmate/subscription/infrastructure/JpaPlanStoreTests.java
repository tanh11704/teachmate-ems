package com.ems.teachmate.subscription.infrastructure;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.subscription.application.port.out.PlanStore;
import com.ems.teachmate.subscription.domain.exception.PlanCodeTakenException;
import com.ems.teachmate.subscription.domain.exception.PlanVersionConflictException;
import com.ems.teachmate.subscription.domain.model.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest
class JpaPlanStoreTests {
  private static final UUID ACTOR = UUID.fromString("00000000-0000-4000-8000-000000000002");
  private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MICROS);
  @Autowired PlanStore store;
  @Autowired JdbcTemplate jdbc;
  @Autowired PlatformTransactionManager transactions;

  @Test
  void roundTripsPlanVersionsAndTerms() {
    Plan plan = plan();
    store.insertPlan(plan);
    PlanVersion next =
        plan.scheduleVersion(
            UUID.randomUUID(), 1, terms(), NOW.plusSeconds(60), "Phiên bản mới", ACTOR, NOW);
    store.appendVersion(plan.id(), next);
    Plan loaded = store.findByCode(plan.code()).orElseThrow();
    assertThat(loaded.versions()).containsExactlyElementsOf(plan.versions());
    assertThat(loaded.id()).isEqualTo(plan.id());
    assertThat(loaded.name()).isEqualTo(plan.name());
    assertThat(loaded.audience()).isEqualTo(plan.audience());
    assertThat(store.findById(plan.id())).isPresent();
    assertThat(store.findById(UUID.randomUUID())).isEmpty();
    assertThat(store.findAll()).extracting(Plan::code).contains(plan.code());
  }

  @Test
  void resolvesAndReassignsDefaultsThenRestoresOriginal() {
    Plan original = store.findDefault(SubscriberKind.PERSONAL).orElseThrow();
    Plan plan = plan();
    store.insertPlan(plan);
    try {
      store.assignDefault(SubscriberKind.PERSONAL, plan.id(), ACTOR, NOW);
      assertThat(store.findDefault(SubscriberKind.PERSONAL).orElseThrow().code())
          .isEqualTo(plan.code());
      assertThat(store.defaults()).containsEntry(SubscriberKind.PERSONAL, plan.code());
    } finally {
      store.assignDefault(SubscriberKind.PERSONAL, original.id(), ACTOR, NOW);
    }
  }

  @Test
  void translatesCodeAndVersionConstraintConflicts() {
    Plan plan = plan();
    store.insertPlan(plan);
    Plan duplicate =
        Plan.create(
            UUID.randomUUID(),
            plan.code(),
            "Trùng",
            PlanAudience.TEACHER,
            terms(),
            null,
            "Kiểm thử",
            ACTOR,
            NOW);
    assertThatThrownBy(() -> store.insertPlan(duplicate))
        .isInstanceOf(PlanCodeTakenException.class);
    PlanVersion sameNumber =
        new PlanVersion(UUID.randomUUID(), 1, NOW.plusSeconds(1), terms(), "Trùng", ACTOR, NOW);
    assertThatThrownBy(() -> store.appendVersion(plan.id(), sameNumber))
        .isInstanceOf(PlanVersionConflictException.class);
    PlanVersion sameDate = new PlanVersion(UUID.randomUUID(), 2, NOW, terms(), "Trùng", ACTOR, NOW);
    assertThatThrownBy(() -> store.appendVersion(plan.id(), sameDate))
        .isInstanceOf(PlanVersionConflictException.class);
    assertThat(store.findById(plan.id()).orElseThrow().versions()).hasSize(1);
  }

  @Test
  void rejectsUnknownStoredFeatureInsteadOfSilentlyIgnoringIt() {
    Plan plan = plan();
    store.insertPlan(plan);
    new TransactionTemplate(transactions)
        .executeWithoutResult(
            status -> {
              jdbc.update(
                  "INSERT INTO subscription.plan_version_features VALUES (?, 'UNKNOWN_FEATURE')",
                  plan.latestVersion().id());
              assertThatThrownBy(() -> store.findById(plan.id()))
                  .isInstanceOf(IllegalStateException.class);
              status.setRollbackOnly();
            });
  }

  private Plan plan() {
    return Plan.create(
        UUID.randomUUID(),
        new PlanCode("TEST_" + UUID.randomUUID().toString().replace("-", "").toUpperCase()),
        "Gói kiểm thử",
        PlanAudience.TEACHER,
        terms(),
        null,
        "Kiểm thử",
        ACTOR,
        NOW);
  }

  private PlanTerms terms() {
    Map<QuotaCode, QuotaLimit> quotas = new EnumMap<>(QuotaCode.class);
    quotas.put(QuotaCode.ACTIVE_STUDENTS, QuotaLimit.of(0));
    quotas.put(QuotaCode.CLASSROOMS, QuotaLimit.of(10));
    quotas.put(QuotaCode.TEACHER_SEATS, QuotaLimit.unbounded());
    return new PlanTerms(Set.of(FeatureCode.QUESTION_IMPORT), quotas);
  }
}
