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
  private static final Instant NOW = Instant.parse("2026-10-18T00:00:00Z");

  @Test
  void expiryIsExclusiveAndDoesNotDependOnMachineTime() {
    JoinTarget target = target(ClassroomStatus.ACTIVE, null, NOW);
    assertThatCode(() -> target.requireOpen(NOW.minusNanos(1))).doesNotThrowAnyException();
    assertThatThrownBy(() -> target.requireOpen(NOW))
        .isInstanceOfSatisfying(
            EnrollmentRejectedException.class,
            e ->
                org.assertj.core.api.Assertions.assertThat(e.code())
                    .isEqualTo("CLASSROOM_JOIN_CODE_INVALID"));
  }

  @Test
  void archivedClassCannotBeJoinedEvenWithoutExpiry() {
    assertThatThrownBy(() -> target(ClassroomStatus.ARCHIVED, null, null).requireOpen(NOW))
        .isInstanceOf(EnrollmentRejectedException.class);
  }

  @Test
  void availableLastSeatAndFullClassAndUnlimitedCapacity() {
    JoinTarget target = target(ClassroomStatus.ACTIVE, 25, null);
    assertThatCode(() -> target.requireCapacity(24)).doesNotThrowAnyException();
    assertThatThrownBy(() -> target.requireCapacity(25))
        .isInstanceOf(EnrollmentRejectedException.class);
    assertThatCode(() -> target(ClassroomStatus.ACTIVE, null, null).requireCapacity(10000))
        .doesNotThrowAnyException();
  }

  private JoinTarget target(ClassroomStatus status, Integer capacity, Instant expiry) {
    return new JoinTarget(
        UUID.randomUUID(), UUID.randomUUID(), "Toán", "Toán", null, status, capacity, expiry);
  }
}
