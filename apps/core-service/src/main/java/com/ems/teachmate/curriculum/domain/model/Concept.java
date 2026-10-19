package com.ems.teachmate.curriculum.domain.model;

import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** A unit of knowledge or skill taught in a lesson; questions are mapped to concepts. */
public record Concept(
    UUID id,
    UUID workspaceId,
    UUID subjectId,
    UUID topicId,
    String name,
    String description,
    int sortOrder,
    UUID createdBy,
    Instant createdAt,
    Instant updatedAt) {
  public Concept {
    Objects.requireNonNull(id);
    Objects.requireNonNull(workspaceId);
    Objects.requireNonNull(subjectId);
    Objects.requireNonNull(topicId);
    Objects.requireNonNull(createdBy);
    name =
        CurriculumText.required(
            name, CurriculumText.NAME_MAX_LENGTH, CurriculumErrorCode.NAME_INVALID, "/name");
    description =
        CurriculumText.optional(
            description, 1000, CurriculumErrorCode.DESCRIPTION_INVALID, "/description");
    sortOrder = CurriculumText.sortOrder(sortOrder);
  }

  public static Concept create(
      Topic lesson, String name, String description, int sortOrder, UUID createdBy, Instant now) {
    requireLesson(lesson);
    return new Concept(
        UUID.randomUUID(),
        lesson.workspaceId(),
        lesson.subjectId(),
        lesson.id(),
        name,
        description,
        sortOrder,
        createdBy,
        now,
        now);
  }

  public Concept update(String nextName, String nextDescription, Instant now) {
    return new Concept(
        id,
        workspaceId,
        subjectId,
        topicId,
        nextName,
        nextDescription,
        sortOrder,
        createdBy,
        createdAt,
        now);
  }

  /** Moves the concept to another lesson of the same subject. */
  public Concept moveTo(Topic lesson, int nextSortOrder, Instant now) {
    requireLesson(lesson);
    if (!lesson.subjectId().equals(subjectId))
      throw new InvalidCurriculumDataException(CurriculumErrorCode.INVALID_PARENT, "/topicId");
    return new Concept(
        id,
        workspaceId,
        subjectId,
        lesson.id(),
        name,
        description,
        nextSortOrder,
        createdBy,
        createdAt,
        now);
  }

  public Concept withSortOrder(int nextSortOrder, Instant now) {
    return new Concept(
        id,
        workspaceId,
        subjectId,
        topicId,
        name,
        description,
        nextSortOrder,
        createdBy,
        createdAt,
        now);
  }

  private static void requireLesson(Topic topic) {
    if (!topic.isLesson())
      throw new InvalidCurriculumDataException(CurriculumErrorCode.INVALID_PARENT, "/topicId");
  }
}
