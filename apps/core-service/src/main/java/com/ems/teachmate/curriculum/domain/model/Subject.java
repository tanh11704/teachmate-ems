package com.ems.teachmate.curriculum.domain.model;

import com.ems.teachmate.curriculum.domain.exception.CurriculumConflictException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record Subject(
    UUID id,
    UUID workspaceId,
    String name,
    String gradeLevel,
    String framework,
    SubjectStatus status,
    UUID createdBy,
    Instant createdAt,
    Instant updatedAt) {
  public Subject {
    Objects.requireNonNull(id);
    Objects.requireNonNull(workspaceId);
    Objects.requireNonNull(status);
    Objects.requireNonNull(createdBy);
    name =
        CurriculumText.required(
            name, CurriculumText.NAME_MAX_LENGTH, CurriculumErrorCode.NAME_INVALID, "/name");
    gradeLevel =
        CurriculumText.required(
            gradeLevel, 80, CurriculumErrorCode.GRADE_LEVEL_INVALID, "/gradeLevel");
    framework =
        CurriculumText.optional(
            framework, 120, CurriculumErrorCode.FRAMEWORK_INVALID, "/framework");
  }

  public static Subject create(
      UUID workspaceId,
      String name,
      String gradeLevel,
      String framework,
      UUID createdBy,
      Instant now) {
    return new Subject(
        UUID.randomUUID(),
        workspaceId,
        name,
        gradeLevel,
        framework,
        SubjectStatus.ACTIVE,
        createdBy,
        now,
        now);
  }

  public Subject update(String nextName, String nextGradeLevel, String nextFramework, Instant now) {
    requireActive();
    return new Subject(
        id,
        workspaceId,
        nextName,
        nextGradeLevel,
        nextFramework,
        status,
        createdBy,
        createdAt,
        now);
  }

  public Subject archive(Instant now) {
    if (status == SubjectStatus.ARCHIVED) return this;
    return new Subject(
        id,
        workspaceId,
        name,
        gradeLevel,
        framework,
        SubjectStatus.ARCHIVED,
        createdBy,
        createdAt,
        now);
  }

  public Subject restore(Instant now) {
    if (status == SubjectStatus.ACTIVE)
      throw new CurriculumConflictException(CurriculumErrorCode.SUBJECT_ACTIVE);
    return new Subject(
        id,
        workspaceId,
        name,
        gradeLevel,
        framework,
        SubjectStatus.ACTIVE,
        createdBy,
        createdAt,
        now);
  }

  /** Chapters, lessons and concepts of an archived subject are read-only. */
  public void requireActive() {
    if (status == SubjectStatus.ARCHIVED)
      throw new CurriculumConflictException(CurriculumErrorCode.SUBJECT_ARCHIVED);
  }
}
