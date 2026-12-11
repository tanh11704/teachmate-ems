package com.ems.teachmate.subscription.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.subscription.domain.exception.ActiveStudentSnapshotConflictException;
import com.ems.teachmate.subscription.domain.exception.InvalidSubscriptionDataException;
import com.ems.teachmate.subscription.domain.model.ActiveStudentSnapshot;
import com.ems.teachmate.subscription.domain.service.ActiveStudentRule;
import java.time.Instant;
import java.time.YearMonth;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class ActiveStudentSnapshotTest {
  private static final UUID ID = UUID.randomUUID();
  private static final UUID WORKSPACE = UUID.randomUUID();
  private static final UUID STUDENT = UUID.randomUUID();
  private static final UUID ADMIN = UUID.randomUUID();
  private static final YearMonth MONTH = YearMonth.of(2026, 11);
  private static final Instant NOW = Instant.parse("2026-12-01T00:00:00.123456789Z");

  @ParameterizedTest
  @ValueSource(
      strings = {
        "id",
        "workspace",
        "cycle",
        "students",
        "time",
        "revision",
        "version",
        "actor",
        "reason",
        "laterJob"
      })
  void rejectsInvalidSnapshotState(String invalid) {
    assertThatThrownBy(
            () ->
                new ActiveStudentSnapshot(
                    invalid.equals("id") ? null : ID,
                    invalid.equals("workspace") ? null : WORKSPACE,
                    invalid.equals("cycle") ? null : MONTH,
                    invalid.equals("revision") ? 0 : invalid.equals("laterJob") ? 2 : 1,
                    invalid.equals("version") ? 0 : 1,
                    invalid.equals("students") ? null : Set.of(STUDENT),
                    invalid.equals("time") ? null : NOW,
                    invalid.equals("actor") ? "Lý do" : null,
                    invalid.equals("reason") ? ADMIN : null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void closesJobSnapshotAndDefensivelyCopiesStudents() {
    Set<UUID> source = new HashSet<>(Set.of(STUDENT));
    ActiveStudentSnapshot snapshot =
        ActiveStudentSnapshot.closedByJob(WORKSPACE, MONTH, source, NOW);
    source.clear();
    assertThat(snapshot.id()).isNotNull();
    assertThat(snapshot.workspaceId()).isEqualTo(WORKSPACE);
    assertThat(snapshot.cycle()).isEqualTo(MONTH);
    assertThat(snapshot.revision()).isEqualTo(1);
    assertThat(snapshot.ruleVersion()).isEqualTo(ActiveStudentRule.VERSION);
    assertThat(snapshot.studentCount()).isEqualTo(1);
    assertThat(snapshot.students()).containsExactly(STUDENT);
    assertThat(snapshot.computedAt()).isEqualTo(Instant.parse("2026-12-01T00:00:00.123456Z"));
    assertThat(snapshot.reason()).isNull();
    assertThat(snapshot.createdBy()).isNull();
    assertThatThrownBy(() -> snapshot.students().clear())
        .isInstanceOf(UnsupportedOperationException.class);
  }

  @ParameterizedTest
  @ValueSource(ints = {-1, 1, 2})
  void rejectsStaleFirstAndSubsequentRevision(int expected) {
    assertThatThrownBy(
            () ->
                ActiveStudentSnapshot.firstByAdmin(
                    WORKSPACE, MONTH, expected, Set.of(), "Lý do", ADMIN, NOW))
        .isInstanceOf(ActiveStudentSnapshotConflictException.class);
    ActiveStudentSnapshot snapshot =
        new ActiveStudentSnapshot(ID, WORKSPACE, MONTH, 3, 1, Set.of(), NOW, "Lý do", ADMIN);
    assertThatThrownBy(() -> snapshot.revise(expected, Set.of(STUDENT), "Lý do", ADMIN, NOW))
        .isInstanceOf(ActiveStudentSnapshotConflictException.class);
  }

  @Test
  void appendsRevisionPreservingPriorSnapshotAndRejectsNoDifference() {
    ActiveStudentSnapshot first =
        ActiveStudentSnapshot.firstByAdmin(
            WORKSPACE, MONTH, 0, Set.of(STUDENT), " Đối soát ", ADMIN, NOW);
    assertThat(first.reason()).isEqualTo("Đối soát");
    assertThat(first.revision()).isEqualTo(1);
    ActiveStudentSnapshot next =
        first.revise(1, Set.of(UUID.randomUUID()), "A".repeat(500), ADMIN, NOW.plusSeconds(1));
    assertThat(next.revision()).isEqualTo(2);
    assertThat(next.id()).isNotEqualTo(first.id());
    assertThat(next.workspaceId()).isEqualTo(first.workspaceId());
    assertThat(next.cycle()).isEqualTo(MONTH);
    assertThat(next.createdBy()).isEqualTo(ADMIN);
    assertThat(next.reason()).hasSize(500);
    assertThat(next.computedAt()).isAfter(first.computedAt());
    assertThat(first.students()).containsExactly(STUDENT);
    assertThat(first.revision()).isEqualTo(1);
    assertThatThrownBy(() -> first.revise(1, new HashSet<>(Set.of(STUDENT)), "Lý do", ADMIN, NOW))
        .isInstanceOf(InvalidSubscriptionDataException.class)
        .hasFieldOrPropertyWithValue("field", "month")
        .hasMessage("Số liệu không thay đổi so với bản đã chốt.");
    ActiveStudentSnapshot differentRule =
        new ActiveStudentSnapshot(ID, WORKSPACE, MONTH, 1, 2, Set.of(STUDENT), NOW, null, null);
    ActiveStudentSnapshot revised =
        differentRule.revise(1, Set.of(STUDENT), " Quy tắc ", ADMIN, NOW);
    assertThat(revised.ruleVersion()).isEqualTo(ActiveStudentRule.VERSION);
    assertThat(revised.revision()).isEqualTo(2);
    assertThat(revised.students()).containsExactly(STUDENT);
    assertThat(revised.reason()).isEqualTo("Quy tắc");
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" ", "\t"})
  void rejectsMissingOrBlankAdminReason(String reason) {
    assertThatThrownBy(
            () ->
                ActiveStudentSnapshot.firstByAdmin(
                    WORKSPACE, MONTH, 0, Set.of(), reason, ADMIN, NOW))
        .isInstanceOf(InvalidSubscriptionDataException.class)
        .hasFieldOrPropertyWithValue("field", "reason");
    assertThatThrownBy(
            () ->
                ActiveStudentSnapshot.closedByJob(WORKSPACE, MONTH, Set.of(), NOW)
                    .revise(1, Set.of(STUDENT), reason, ADMIN, NOW))
        .isInstanceOf(InvalidSubscriptionDataException.class)
        .hasFieldOrPropertyWithValue("field", "reason");
  }

  @Test
  void rejectsMissingAdminActor() {
    assertThatThrownBy(
            () ->
                ActiveStudentSnapshot.firstByAdmin(
                    WORKSPACE, MONTH, 0, Set.of(), "Lý do", null, NOW))
        .isInstanceOf(IllegalArgumentException.class);
    ActiveStudentSnapshot snapshot =
        ActiveStudentSnapshot.closedByJob(WORKSPACE, MONTH, Set.of(), NOW);
    assertThatThrownBy(() -> snapshot.revise(1, Set.of(STUDENT), "Lý do", null, NOW))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void rejectsOverlongReasonWithFieldError() {
    assertThatThrownBy(
            () ->
                ActiveStudentSnapshot.firstByAdmin(
                    WORKSPACE, MONTH, 0, Set.of(), "A".repeat(501), ADMIN, NOW))
        .isInstanceOf(InvalidSubscriptionDataException.class)
        .hasFieldOrPropertyWithValue("field", "reason");
  }
}
