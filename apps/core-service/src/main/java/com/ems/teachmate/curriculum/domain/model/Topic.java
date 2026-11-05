package com.ems.teachmate.curriculum.domain.model;

import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record Topic(
    UUID id,
    UUID workspaceId,
    UUID subjectId,
    UUID parentId,
    TopicKind kind,
    String name,
    int sortOrder,
    UUID createdBy,
    Instant createdAt,
    Instant updatedAt) {
  public Topic {
    Objects.requireNonNull(id);
    Objects.requireNonNull(workspaceId);
    Objects.requireNonNull(subjectId);
    Objects.requireNonNull(kind);
    Objects.requireNonNull(createdBy);
    if ((kind == TopicKind.CHAPTER) != (parentId == null))
      throw new InvalidCurriculumDataException(CurriculumErrorCode.INVALID_PARENT, "/parentId");
    name =
        CurriculumText.required(
            name, CurriculumText.NAME_MAX_LENGTH, CurriculumErrorCode.NAME_INVALID, "/name");
    sortOrder = CurriculumText.sortOrder(sortOrder);
  }

  public static Topic createChapter(
      Subject subject, String name, int sortOrder, UUID createdBy, Instant now) {
    return new Topic(
        UUID.randomUUID(),
        subject.workspaceId(),
        subject.id(),
        null,
        TopicKind.CHAPTER,
        name,
        sortOrder,
        createdBy,
        now,
        now);
  }

  public static Topic createLesson(
      Topic chapter, String name, int sortOrder, UUID createdBy, Instant now) {
    requireChapter(chapter);
    return new Topic(
        UUID.randomUUID(),
        chapter.workspaceId(),
        chapter.subjectId(),
        chapter.id(),
        TopicKind.LESSON,
        name,
        sortOrder,
        createdBy,
        now,
        now);
  }

  public boolean isLesson() {
    return kind == TopicKind.LESSON;
  }

  public Topic rename(String nextName, Instant now) {
    return new Topic(
        id, workspaceId, subjectId, parentId, kind, nextName, sortOrder, createdBy, createdAt, now);
  }

  /** Moves a lesson to another chapter of the same subject; chapters cannot be moved. */
  public Topic moveTo(Topic chapter, int nextSortOrder, Instant now) {
    if (!isLesson())
      throw new InvalidCurriculumDataException(CurriculumErrorCode.INVALID_PARENT, "/parentId");
    requireChapter(chapter);
    if (!chapter.subjectId().equals(subjectId))
      throw new InvalidCurriculumDataException(CurriculumErrorCode.INVALID_PARENT, "/parentId");
    return new Topic(
        id,
        workspaceId,
        subjectId,
        chapter.id(),
        kind,
        name,
        nextSortOrder,
        createdBy,
        createdAt,
        now);
  }

  public Topic withSortOrder(int nextSortOrder, Instant now) {
    return new Topic(
        id, workspaceId, subjectId, parentId, kind, name, nextSortOrder, createdBy, createdAt, now);
  }

  private static void requireChapter(Topic parent) {
    if (parent.kind() != TopicKind.CHAPTER)
      throw new InvalidCurriculumDataException(CurriculumErrorCode.INVALID_PARENT, "/parentId");
  }
}
