package com.ems.teachmate.curriculum.application.query;

import com.ems.teachmate.curriculum.domain.model.Subject;
import java.time.Instant;
import java.util.UUID;

public record SubjectView(
    UUID id,
    UUID workspaceId,
    String name,
    String gradeLevel,
    String framework,
    String status,
    Instant createdAt,
    Instant updatedAt) {
  public static SubjectView from(Subject subject) {
    return new SubjectView(
        subject.id(),
        subject.workspaceId(),
        subject.name(),
        subject.gradeLevel(),
        subject.framework(),
        subject.status().name(),
        subject.createdAt(),
        subject.updatedAt());
  }
}
