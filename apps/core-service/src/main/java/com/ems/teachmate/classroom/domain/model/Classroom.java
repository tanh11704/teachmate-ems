package com.ems.teachmate.classroom.domain.model;

import java.time.Instant;
import java.util.UUID;

public record Classroom(
    UUID id,
    UUID workspaceId,
    UUID createdBy,
    String name,
    String subject,
    String gradeLevel,
    String joinCode,
    ClassroomStatus status,
    Instant createdAt,
    Instant updatedAt) {
  public Classroom update(String nextName, String nextSubject, String nextGradeLevel, Instant now) {
    return new Classroom(
        id,
        workspaceId,
        createdBy,
        nextName,
        nextSubject,
        nextGradeLevel,
        joinCode,
        status,
        createdAt,
        now);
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
        joinCode,
        ClassroomStatus.ARCHIVED,
        createdAt,
        now);
  }
}
