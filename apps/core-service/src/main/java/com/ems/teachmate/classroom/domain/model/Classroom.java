package com.ems.teachmate.classroom.domain.model;

import com.ems.teachmate.classroom.domain.exception.InvalidAcademicYearException;
import java.time.Instant;
import java.util.UUID;

public record Classroom(
    UUID id,
    UUID workspaceId,
    UUID createdBy,
    String name,
    String subject,
    String gradeLevel,
    String academicYear,
    String joinCode,
    ClassroomStatus status,
    Instant createdAt,
    Instant updatedAt,
    Instant archivedAt) {
  public Classroom update(
      String nextName,
      String nextSubject,
      String nextGradeLevel,
      String nextAcademicYear,
      Instant now) {
    return new Classroom(
        id,
        workspaceId,
        createdBy,
        nextName,
        nextSubject,
        nextGradeLevel,
        normalizeAcademicYear(nextAcademicYear),
        joinCode,
        status,
        createdAt,
        now,
        archivedAt);
  }

  public static String normalizeAcademicYear(String value) {
    if (value == null || value.isBlank()) return null;
    String normalized = value.trim();
    if (!normalized.matches("[0-9]{4}-[0-9]{4}")
        || Integer.parseInt(normalized.substring(5))
            != Integer.parseInt(normalized.substring(0, 4)) + 1)
      throw new InvalidAcademicYearException();
    return normalized;
  }

  public Classroom archive(Instant now) {
    if (status == ClassroomStatus.ARCHIVED) return this;
    return new Classroom(
        id,
        workspaceId,
        createdBy,
        name,
        subject,
        gradeLevel,
        academicYear,
        joinCode,
        ClassroomStatus.ARCHIVED,
        createdAt,
        now,
        now);
  }
}
