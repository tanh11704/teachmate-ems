package com.ems.teachmate.classroom.application.query;

import com.ems.teachmate.classroom.domain.model.Classroom;
import java.time.Instant;
import java.util.UUID;

public record ClassroomView(
    UUID id,
    UUID workspaceId,
    String name,
    String subject,
    String gradeLevel,
    String academicYear,
    String joinCode,
    String status,
    Instant createdAt,
    Instant updatedAt,
    Integer capacity,
    Instant joinCodeExpiresAt,
    long activeEnrollmentCount) {
  public static ClassroomView from(Classroom classroom, ClassroomJoinSummary summary) {
    return new ClassroomView(
        classroom.id(),
        classroom.workspaceId(),
        classroom.name(),
        classroom.subject(),
        classroom.gradeLevel(),
        classroom.academicYear(),
        classroom.joinCode(),
        classroom.status().name(),
        classroom.createdAt(),
        classroom.updatedAt(),
        summary.capacity(),
        summary.joinCodeExpiresAt(),
        summary.activeEnrollmentCount());
  }
}
