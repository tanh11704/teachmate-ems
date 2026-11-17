package com.ems.teachmate.subscription.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.subscription.domain.exception.InvalidEffectiveDateException;
import com.ems.teachmate.subscription.domain.exception.InvalidPlanTermsException;
import com.ems.teachmate.subscription.domain.exception.PlanAudienceMismatchException;
import com.ems.teachmate.subscription.domain.exception.PlanVersionConflictException;
import com.ems.teachmate.subscription.domain.model.Plan;
import com.ems.teachmate.subscription.domain.model.PlanAudience;
import com.ems.teachmate.subscription.domain.model.PlanCode;
import com.ems.teachmate.subscription.domain.model.PlanTerms;
import com.ems.teachmate.subscription.domain.model.PlanVersion;
import com.ems.teachmate.subscription.domain.model.QuotaCode;
import com.ems.teachmate.subscription.domain.model.QuotaLimit;
import com.ems.teachmate.subscription.domain.model.SubscriberKind;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class PlanTest {
  private static final Instant NOW = Instant.parse("2026-11-17T00:00:00Z");
  private static final UUID ACTOR = UUID.randomUUID();

  @Test
  void createsFirstVersionAtNowAndTrimsText() {
    Plan plan = create(null, " Gói giáo viên ", " Ban đầu ");
    assertThat(plan.name()).isEqualTo("Gói giáo viên");
    assertThat(plan.versions()).containsExactly(plan.latestVersion());
    PlanVersion first = plan.latestVersion();
    assertThat(first.version()).isEqualTo(1);
    assertThat(first.id()).isNotNull();
    assertThat(first.effectiveFrom()).isEqualTo(NOW);
    assertThat(first.changeNote()).isEqualTo("Ban đầu");
    assertThat(first.createdBy()).isEqualTo(ACTOR);
    assertThat(first.createdAt()).isEqualTo(NOW);
    assertThat(first.terms()).isEqualTo(terms());
  }

  @Test
  void schedulesVersionsWithoutChangingHistoryAndResolvesEffectiveBoundaries() {
    Plan plan = create(NOW.plusSeconds(10), "Gói", "Đầu tiên");
    PlanVersion first = plan.latestVersion();
    UUID nextId = UUID.randomUUID();
    PlanVersion second =
        plan.scheduleVersion(nextId, 1, terms(), NOW.plusSeconds(20), " Mới ", ACTOR, NOW);
    PlanVersion third =
        plan.scheduleVersion(
            UUID.randomUUID(), 2, terms(), null, "Tiếp", ACTOR, NOW.plusSeconds(30));
    assertThat(second.id()).isEqualTo(nextId);
    assertThat(second.version()).isEqualTo(2);
    assertThat(second.changeNote()).isEqualTo("Mới");
    assertThat(third.version()).isEqualTo(3);
    assertThat(third.effectiveFrom()).isEqualTo(NOW.plusSeconds(30));
    assertThat(plan.versions()).containsExactly(first, second, third);
    assertThat(plan.effectiveVersionAt(NOW)).isEmpty();
    assertThat(plan.effectiveVersionAt(NOW.plusSeconds(10))).contains(first);
    assertThat(plan.effectiveVersionAt(NOW.plusSeconds(19))).contains(first);
    assertThat(plan.effectiveVersionAt(NOW.plusSeconds(20))).contains(second);
    assertThat(plan.effectiveVersionAt(NOW.plusSeconds(29))).contains(second);
    assertThat(plan.effectiveVersionAt(NOW.plusSeconds(30))).contains(third);
    assertThat(plan.effectiveVersionAt(NOW.plusSeconds(100))).contains(third);
  }

  @Test
  void rejectsPastDatesAndDatesNotAfterLatestWithoutAppending() {
    assertThatThrownBy(() -> create(NOW.minusNanos(1), "Gói", "Ghi chú"))
        .isInstanceOf(InvalidEffectiveDateException.class);
    Plan plan = create(NOW.plusSeconds(10), "Gói", "Ghi chú");
    for (Instant effective :
        List.of(NOW.minusNanos(1), NOW, NOW.plusSeconds(9), NOW.plusSeconds(10))) {
      assertThatThrownBy(
              () ->
                  plan.scheduleVersion(UUID.randomUUID(), 1, terms(), effective, "Mới", ACTOR, NOW))
          .isInstanceOf(InvalidEffectiveDateException.class);
    }
    assertThatThrownBy(
            () -> plan.scheduleVersion(UUID.randomUUID(), 1, terms(), null, "Mới", ACTOR, NOW))
        .isInstanceOf(InvalidEffectiveDateException.class);
    assertThat(plan.versions()).hasSize(1);
  }

  @Test
  void restoresPastVersionsInOrderAndProtectsCollections() {
    PlanVersion first =
        new PlanVersion(
            UUID.randomUUID(), 1, NOW.minusSeconds(20), terms(), "Cũ", ACTOR, NOW.minusSeconds(30));
    PlanVersion second =
        new PlanVersion(
            UUID.randomUUID(),
            2,
            NOW.minusSeconds(10),
            terms(),
            "Mới",
            ACTOR,
            NOW.minusSeconds(15));
    List<PlanVersion> input = new ArrayList<>(List.of(second, first));
    Plan plan =
        Plan.restore(
            UUID.randomUUID(), new PlanCode("TEST_PLAN"), "Gói", PlanAudience.CENTER, input);
    input.clear();
    assertThat(plan.versions()).containsExactly(first, second);
    assertThat(plan.latestVersion()).isEqualTo(second);
    assertThat(plan.effectiveVersionAt(NOW)).contains(second);
    assertThatThrownBy(() -> plan.versions().clear())
        .isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void restrictsAudienceToItsSubscriberKind() {
    for (PlanAudience audience : PlanAudience.values()) {
      for (SubscriberKind kind : SubscriberKind.values()) {
        boolean expected = (audience == PlanAudience.TEACHER) == (kind == SubscriberKind.PERSONAL);
        assertThat(audience.appliesTo(kind)).isEqualTo(expected);
        if (expected) {
          audience.requireAppliesTo(kind);
        } else {
          assertThatThrownBy(() -> audience.requireAppliesTo(kind))
              .isInstanceOf(PlanAudienceMismatchException.class);
        }
      }
      assertThat(audience.appliesTo(null)).isFalse();
    }
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" ", "\t"})
  void rejectsMissingNamesAndNotes(String text) {
    assertThatThrownBy(() -> create(null, text, "Ghi chú"))
        .isInstanceOf(InvalidPlanTermsException.class);
    assertThatThrownBy(() -> create(null, "Gói", text))
        .isInstanceOf(InvalidPlanTermsException.class);
    Plan plan = create(null, "Gói", "Ghi chú");
    assertThatThrownBy(
            () ->
                plan.scheduleVersion(
                    UUID.randomUUID(), 1, terms(), NOW.plusSeconds(1), text, ACTOR, NOW))
        .isInstanceOf(InvalidPlanTermsException.class);
    assertThat(plan.versions()).hasSize(1);
  }

  @Test
  void enforcesNameAndNoteLengthBoundaries() {
    assertThat(create(null, "A".repeat(120), "B".repeat(500)).name()).hasSize(120);
    assertThatThrownBy(() -> create(null, "A".repeat(121), "Ghi chú"))
        .isInstanceOf(InvalidPlanTermsException.class);
    assertThatThrownBy(() -> create(null, "Gói", "B".repeat(501)))
        .isInstanceOf(InvalidPlanTermsException.class);
    assertThatThrownBy(
            () -> new PlanVersion(UUID.randomUUID(), 0, NOW, terms(), "Ghi chú", ACTOR, NOW))
        .isInstanceOf(InvalidPlanTermsException.class);
  }

  @Test
  void rejectsStaleAndReplayedVersionWithoutAppending() {
    Plan plan = create(null, "Gói", "Ghi chú");
    plan.scheduleVersion(UUID.randomUUID(), 1, terms(), null, "Mới", ACTOR, NOW.plusSeconds(1));
    assertThatThrownBy(
            () ->
                plan.scheduleVersion(
                    UUID.randomUUID(), 1, terms(), null, "Gửi lại", ACTOR, NOW.plusSeconds(2)))
        .isInstanceOf(PlanVersionConflictException.class);
    assertThat(plan.versions()).hasSize(2);
  }

  private Plan create(Instant effective, String name, String note) {
    return Plan.create(
        UUID.randomUUID(),
        new PlanCode("TEACHER_FREE"),
        name,
        PlanAudience.TEACHER,
        terms(),
        effective,
        note,
        ACTOR,
        NOW);
  }

  private PlanTerms terms() {
    Map<QuotaCode, QuotaLimit> quotas = new EnumMap<>(QuotaCode.class);
    for (QuotaCode code : QuotaCode.values()) {
      quotas.put(code, QuotaLimit.of(10));
    }
    return new PlanTerms(Set.of(), quotas);
  }
}
