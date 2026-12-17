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
    UUID relatedNodeId,
    String relatedName,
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

  public static CurriculumChange restored(Subject subject, UUID actorId, Instant occurredAt) {
    return subjectChange(
        subject, CurriculumChangeAction.RESTORED, null, subject.name(), actorId, occurredAt);
  }

  public static CurriculumChange reordered(Subject subject, UUID actorId, Instant occurredAt) {
    return subjectChange(
        subject, CurriculumChangeAction.REORDERED, null, subject.name(), actorId, occurredAt);
  }

  public static CurriculumChange created(
      Topic topic, Topic parent, UUID actorId, Instant occurredAt) {
    return topicChange(
        topic,
        CurriculumChangeAction.CREATED,
        null,
        topic.name(),
        null,
        parent,
        actorId,
        occurredAt);
  }

  public static CurriculumChange renamed(
      Topic before, Topic after, UUID actorId, Instant occurredAt) {
    return topicChange(
        after,
        CurriculumChangeAction.RENAMED,
        before.name(),
        after.name(),
        null,
        null,
        actorId,
        occurredAt);
  }

  public static CurriculumChange moved(
      Topic before,
      Topic after,
      Topic oldParent,
      Topic newParent,
      UUID actorId,
      Instant occurredAt) {
    return topicChange(
        after,
        CurriculumChangeAction.MOVED,
        before.name(),
        after.name(),
        oldParent,
        newParent,
        actorId,
        occurredAt);
  }

  public static CurriculumChange reordered(Topic parent, UUID actorId, Instant occurredAt) {
    return topicChange(
        parent,
        CurriculumChangeAction.REORDERED,
        null,
        parent.name(),
        null,
        null,
        actorId,
        occurredAt);
  }

  public static CurriculumChange deleted(
      Topic topic, Topic parent, UUID actorId, Instant occurredAt) {
    return topicChange(
        topic,
        CurriculumChangeAction.DELETED,
        topic.name(),
        null,
        parent,
        null,
        actorId,
        occurredAt);
  }

  public static CurriculumChange created(
      Concept concept, Topic parent, UUID actorId, Instant occurredAt) {
    return conceptChange(
        concept,
        CurriculumChangeAction.CREATED,
        null,
        concept.name(),
        null,
        parent,
        actorId,
        occurredAt);
  }

  public static CurriculumChange renamed(
      Concept before, Concept after, UUID actorId, Instant occurredAt) {
    return conceptChange(
        after,
        CurriculumChangeAction.RENAMED,
        before.name(),
        after.name(),
        null,
        null,
        actorId,
        occurredAt);
  }

  public static CurriculumChange descriptionChanged(
      Concept concept, UUID actorId, Instant occurredAt) {
    return conceptChange(
        concept,
        CurriculumChangeAction.DESCRIPTION_CHANGED,
        null,
        concept.name(),
        null,
        null,
        actorId,
        occurredAt);
  }

  public static CurriculumChange moved(
      Concept before,
      Concept after,
      Topic oldParent,
      Topic newParent,
      UUID actorId,
      Instant occurredAt) {
    return conceptChange(
        after,
        CurriculumChangeAction.MOVED,
        before.name(),
        after.name(),
        oldParent,
        newParent,
        actorId,
        occurredAt);
  }

  public static CurriculumChange archived(Concept concept, UUID actorId, Instant occurredAt) {
    return conceptChange(
        concept,
        CurriculumChangeAction.ARCHIVED,
        null,
        concept.name(),
        null,
        null,
        actorId,
        occurredAt);
  }

  public static CurriculumChange restored(Concept concept, UUID actorId, Instant occurredAt) {
    return conceptChange(
        concept,
        CurriculumChangeAction.RESTORED,
        null,
        concept.name(),
        null,
        null,
        actorId,
        occurredAt);
  }

  public static CurriculumChange deleted(
      Concept concept, Topic parent, UUID actorId, Instant occurredAt) {
    return conceptChange(
        concept,
        CurriculumChangeAction.DELETED,
        concept.name(),
        null,
        parent,
        null,
        actorId,
        occurredAt);
  }

  public static CurriculumChange prerequisiteAdded(
      Concept concept, Concept prerequisite, UUID actorId, Instant at) {
    return prerequisiteAdded(concept, prerequisite.id(), prerequisite.name(), actorId, at);
  }

  public static CurriculumChange prerequisiteAdded(
      Concept concept, UUID relatedNodeId, String relatedName, UUID actorId, Instant at) {
    return prerequisiteChange(
        concept,
        relatedNodeId,
        relatedName,
        CurriculumChangeAction.PREREQUISITE_ADDED,
        actorId,
        at);
  }

  public static CurriculumChange prerequisiteRemoved(
      Concept concept, Concept prerequisite, UUID actorId, Instant at) {
    return prerequisiteRemoved(concept, prerequisite.id(), prerequisite.name(), actorId, at);
  }

  public static CurriculumChange prerequisiteRemoved(
      Concept concept, UUID relatedNodeId, String relatedName, UUID actorId, Instant at) {
    return prerequisiteChange(
        concept,
        relatedNodeId,
        relatedName,
        CurriculumChangeAction.PREREQUISITE_REMOVED,
        actorId,
        at);
  }

  private static CurriculumChange prerequisiteChange(
      Concept concept,
      UUID relatedNodeId,
      String relatedName,
      CurriculumChangeAction action,
      UUID actorId,
      Instant at) {
    return new CurriculumChange(
        UUID.randomUUID(),
        concept.workspaceId(),
        concept.subjectId(),
        CurriculumNodeType.CONCEPT,
        concept.id(),
        action,
        null,
        concept.name(),
        null,
        null,
        null,
        null,
        relatedNodeId,
        relatedName,
        actorId,
        at);
  }

  private static CurriculumChange conceptChange(
      Concept concept,
      CurriculumChangeAction action,
      String nameBefore,
      String nameAfter,
      Topic parentBefore,
      Topic parentAfter,
      UUID actorId,
      Instant occurredAt) {
    return new CurriculumChange(
        UUID.randomUUID(),
        concept.workspaceId(),
        concept.subjectId(),
        CurriculumNodeType.CONCEPT,
        concept.id(),
        action,
        nameBefore,
        nameAfter,
        parentBefore == null ? null : parentBefore.id(),
        parentAfter == null ? null : parentAfter.id(),
        parentBefore == null ? null : parentBefore.name(),
        parentAfter == null ? null : parentAfter.name(),
        null,
        null,
        actorId,
        occurredAt);
  }

  private static CurriculumChange topicChange(
      Topic topic,
      CurriculumChangeAction action,
      String nameBefore,
      String nameAfter,
      Topic parentBefore,
      Topic parentAfter,
      UUID actorId,
      Instant occurredAt) {
    return new CurriculumChange(
        UUID.randomUUID(),
        topic.workspaceId(),
        topic.subjectId(),
        CurriculumNodeType.of(topic),
        topic.id(),
        action,
        nameBefore,
        nameAfter,
        parentBefore == null ? null : parentBefore.id(),
        parentAfter == null ? null : parentAfter.id(),
        parentBefore == null ? null : parentBefore.name(),
        parentAfter == null ? null : parentAfter.name(),
        null,
        null,
        actorId,
        occurredAt);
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
        null,
        null,
        actorId,
        occurredAt);
  }
}
