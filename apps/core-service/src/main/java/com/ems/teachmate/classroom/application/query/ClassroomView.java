package com.ems.teachmate.classroom.application.query;

import com.ems.teachmate.classroom.domain.model.Classroom;
import com.ems.teachmate.classroom.domain.model.ClassroomAccessLevel;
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
    long activeEnrollmentCount,
    String myRole,
    boolean canManage,
    boolean canManageCollaborators) {
  public static ClassroomView from(
      Classroom classroom,
      ClassroomJoinSummary summary,
      ClassroomAccessLevel level,
      boolean workspaceCanManage) {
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
        summary.activeEnrollmentCount(),
        level.apiRole(),
        workspaceCanManage && level.canManageStudents(),
        workspaceCanManage && level.canAdminister());
  }
}
