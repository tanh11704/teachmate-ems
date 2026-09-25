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
    String joinCode,
    String status,
    Instant createdAt,
    Instant updatedAt) {
  public static ClassroomView from(Classroom classroom) {
    return new ClassroomView(
        classroom.id(),
        classroom.workspaceId(),
        classroom.name(),
        classroom.subject(),
        classroom.gradeLevel(),
        classroom.joinCode(),
        classroom.status().name(),
        classroom.createdAt(),
        classroom.updatedAt());
  }
}
