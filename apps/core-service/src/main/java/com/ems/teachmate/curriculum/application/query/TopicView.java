package com.ems.teachmate.curriculum.application.query;

import com.ems.teachmate.curriculum.domain.model.Topic;
import java.time.Instant;
import java.util.UUID;

public record TopicView(
    UUID id,
    UUID subjectId,
    UUID parentId,
    String kind,
    String name,
    int sortOrder,
    Instant createdAt,
    Instant updatedAt) {
  public static TopicView from(Topic topic) {
    return new TopicView(
        topic.id(),
        topic.subjectId(),
        topic.parentId(),
        topic.kind().name(),
        topic.name(),
        topic.sortOrder(),
        topic.createdAt(),
        topic.updatedAt());
  }
}
