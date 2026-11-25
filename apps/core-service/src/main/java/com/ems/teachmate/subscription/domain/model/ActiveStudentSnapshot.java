package com.ems.teachmate.subscription.domain.model;

import com.ems.teachmate.subscription.domain.exception.ActiveStudentSnapshotConflictException;
import com.ems.teachmate.subscription.domain.exception.InvalidSubscriptionDataException;
import com.ems.teachmate.subscription.domain.service.ActiveStudentRule;
import java.time.Instant;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;

public record ActiveStudentSnapshot(
    UUID id,
    UUID workspaceId,
    YearMonth cycle,
    int revision,
    int ruleVersion,
    Set<UUID> students,
    Instant computedAt,
    String reason,
    UUID createdBy) {
  public ActiveStudentSnapshot {
    if (id == null
        || workspaceId == null
        || cycle == null
        || students == null
        || computedAt == null
        || revision < 1
        || ruleVersion < 1
        || (createdBy == null) != (reason == null)
        || (revision > 1 && createdBy == null)) {
      throw new IllegalArgumentException("Dữ liệu chốt học sinh hoạt động không hợp lệ.");
    }
    reason = reason == null ? null : reason.trim();
    if (reason != null && (reason.isEmpty() || reason.length() > 500)) {
      throw new InvalidSubscriptionDataException("reason", "Lý do phải có từ 1 đến 500 ký tự.");
    }
    students = Set.copyOf(students);
    computedAt = computedAt.truncatedTo(ChronoUnit.MICROS);
  }

  public int studentCount() {
    return students.size();
  }

  public static ActiveStudentSnapshot closedByJob(
      UUID workspaceId, YearMonth cycle, Set<UUID> students, Instant now) {
    return new ActiveStudentSnapshot(
        UUID.randomUUID(),
        workspaceId,
        cycle,
        1,
        ActiveStudentRule.VERSION,
        students,
        now,
        null,
        null);
  }

  public static ActiveStudentSnapshot firstByAdmin(
      UUID workspaceId,
      YearMonth cycle,
      int expectedRevision,
      Set<UUID> students,
      String reason,
      UUID actor,
      Instant now) {
    if (expectedRevision != 0) {
      throw new ActiveStudentSnapshotConflictException();
    }
    requireAdmin(actor, reason);
    return new ActiveStudentSnapshot(
        UUID.randomUUID(),
        workspaceId,
        cycle,
        1,
        ActiveStudentRule.VERSION,
        students,
        now,
        reason,
        actor);
  }

  public ActiveStudentSnapshot revise(
      int expectedRevision, Set<UUID> recomputed, String reason, UUID actor, Instant now) {
    if (expectedRevision != revision) {
      throw new ActiveStudentSnapshotConflictException();
    }
    requireAdmin(actor, reason);
    if (students.equals(recomputed) && ruleVersion == ActiveStudentRule.VERSION) {
      throw new InvalidSubscriptionDataException(
          "month", "Số liệu không thay đổi so với bản đã chốt.");
    }
    return new ActiveStudentSnapshot(
        UUID.randomUUID(),
        workspaceId,
        cycle,
        revision + 1,
        ActiveStudentRule.VERSION,
        recomputed,
        now,
        reason,
        actor);
  }

  private static void requireAdmin(UUID actor, String reason) {
    if (actor == null) {
      throw new IllegalArgumentException("Thiếu người thực hiện đối soát.");
    }
    if (reason == null || reason.isBlank()) {
      throw new InvalidSubscriptionDataException("reason", "Lý do phải có từ 1 đến 500 ký tự.");
    }
  }
}
