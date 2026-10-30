package com.ems.teachmate.curriculum.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Labels and parent names captured when a curriculum edit occurs. */
public record CurriculumChange(
    UUID id,
    UUID workspaceId,
    UUID subjectId,
    CurriculumNodeType nodeType,
    UUID nodeId,
    CurriculumChangeAction action,
    String nameBefore,
    String nameAfter,
    UUID parentBefore,
    UUID parentAfter,
    String parentNameBefore,
    String parentNameAfter,
    UUID actorId,
    Instant occurredAt) {
  public CurriculumChange {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(workspaceId, "workspaceId");
    Objects.requireNonNull(subjectId, "subjectId");
    Objects.requireNonNull(nodeType, "nodeType");
    Objects.requireNonNull(nodeId, "nodeId");
    Objects.requireNonNull(action, "action");
    Objects.requireNonNull(actorId, "actorId");
    Objects.requireNonNull(occurredAt, "occurredAt");
  }

  public static CurriculumChange created(Subject subject, UUID actorId, Instant occurredAt) {
    return subjectChange(
        subject, CurriculumChangeAction.CREATED, null, subject.name(), actorId, occurredAt);
  }

  public static CurriculumChange subjectUpdated(
      Subject before, Subject after, UUID actorId, Instant occurredAt) {
    return subjectChange(
        after,
        CurriculumChangeAction.SUBJECT_UPDATED,
        before.name(),
        after.name(),
        actorId,
        occurredAt);
  }

  public static CurriculumChange archived(Subject subject, UUID actorId, Instant occurredAt) {
    return subjectChange(
        subject, CurriculumChangeAction.ARCHIVED, null, subject.name(), actorId, occurredAt);
  }

  public static CurriculumChange reordered(Subject subject, UUID actorId, Instant occurredAt) {
    return subjectChange(
        subject, CurriculumChangeAction.REORDERED, null, subject.name(), actorId, occurredAt);
  }

  private static CurriculumChange subjectChange(
      Subject subject,
      CurriculumChangeAction action,
      String nameBefore,
      String nameAfter,
      UUID actorId,
      Instant occurredAt) {
    return new CurriculumChange(
        UUID.randomUUID(),
        subject.workspaceId(),
        subject.id(),
        CurriculumNodeType.SUBJECT,
        subject.id(),
        action,
        nameBefore,
        nameAfter,
        null,
        null,
        null,
        null,
        actorId,
        occurredAt);
  }
}
