package com.ems.teachmate.subscription.domain.model;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

public record StudentEnrollmentSpan(
    UUID studentId, Instant startedAt, Instant endedAt, Instant classroomArchivedAt) {
  public StudentEnrollmentSpan {
    if (studentId == null || startedAt == null) {
      throw new IllegalArgumentException("Dữ liệu lần ghi danh không hợp lệ.");
    }
    startedAt = startedAt.truncatedTo(ChronoUnit.MICROS);
    endedAt = endedAt == null ? null : endedAt.truncatedTo(ChronoUnit.MICROS);
    classroomArchivedAt =
        classroomArchivedAt == null ? null : classroomArchivedAt.truncatedTo(ChronoUnit.MICROS);
  }

  public Instant effectiveEnd() {
    if (endedAt == null) {
      return classroomArchivedAt;
    }
    return classroomArchivedAt == null || endedAt.isBefore(classroomArchivedAt)
        ? endedAt
        : classroomArchivedAt;
  }

  public boolean isExempt() {
    Instant end = effectiveEnd();
    return end != null && end.isBefore(startedAt.plus(24, ChronoUnit.HOURS));
  }

  public boolean overlaps(Instant from, Instant to) {
    Instant end = effectiveEnd();
    return startedAt.isBefore(to) && (end == null || end.isAfter(from));
  }
}
