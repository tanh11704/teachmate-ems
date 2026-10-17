package com.ems.teachmate.classroom;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.classroom.domain.exception.EnrollmentRejectedException;
import com.ems.teachmate.classroom.domain.model.ClassroomStatus;
import com.ems.teachmate.classroom.domain.model.JoinTarget;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class JoinTargetPolicyTests {
  private static final Instant NOW = Instant.parse("2026-10-17T09:00:00Z");

  @Test
  void expiryIsExclusiveAndDoesNotDependOnTheMachineClock() {
    JoinTarget target = target(ClassroomStatus.ACTIVE, null, NOW, false);
    assertThatCode(() -> target.requireOpen(NOW.minusNanos(1))).doesNotThrowAnyException();
    assertThatThrownBy(() -> target.requireOpen(NOW))
        .isInstanceOfSatisfying(
            EnrollmentRejectedException.class,
            exception ->
                org.assertj.core.api.Assertions.assertThat(exception.code())
                    .isEqualTo("CLASSROOM_JOIN_CODE_INVALID"));
  }

  @Test
  void archivedClassCannotBeJoinedEvenWithoutAnExpiry() {
    assertThatThrownBy(() -> target(ClassroomStatus.ARCHIVED, null, null, false).requireOpen(NOW))
        .isInstanceOfSatisfying(
            EnrollmentRejectedException.class,
            exception ->
                org.assertj.core.api.Assertions.assertThat(exception.code())
                    .isEqualTo("CLASSROOM_ARCHIVED"));
  }

  @Test
  void consentIsEnforcedOnlyWhenRequired() {
    JoinTarget required = target(ClassroomStatus.ACTIVE, null, null, true);
    assertThatThrownBy(() -> required.requireConsent(false))
        .isInstanceOfSatisfying(
            EnrollmentRejectedException.class,
            exception ->
                org.assertj.core.api.Assertions.assertThat(exception.code())
                    .isEqualTo("CLASSROOM_CONSENT_REQUIRED"));
    assertThatCode(() -> required.requireConsent(true)).doesNotThrowAnyException();
    assertThatCode(() -> target(ClassroomStatus.ACTIVE, null, null, false).requireConsent(false))
        .doesNotThrowAnyException();
  }

  @Test
  void lastSeatIsAvailableButAFullClassRejectsNewEnrollments() {
    JoinTarget limited = target(ClassroomStatus.ACTIVE, 25, null, false);
    assertThatCode(() -> limited.requireCapacity(24)).doesNotThrowAnyException();
    assertThatThrownBy(() -> limited.requireCapacity(25))
        .isInstanceOfSatisfying(
            EnrollmentRejectedException.class,
            exception ->
                org.assertj.core.api.Assertions.assertThat(exception.code())
                    .isEqualTo("CLASSROOM_FULL"));
    assertThatCode(() -> target(ClassroomStatus.ACTIVE, null, null, false).requireCapacity(10000))
        .doesNotThrowAnyException();
  }

  private JoinTarget target(
      ClassroomStatus status, Integer capacity, Instant expiry, boolean consentRequired) {
    return new JoinTarget(
        UUID.randomUUID(),
        UUID.randomUUID(),
        "Toán 12",
        "Toán",
        null,
        status,
        capacity,
        expiry,
        consentRequired);
  }
}
