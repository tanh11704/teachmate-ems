package com.ems.teachmate.curriculum.application.query;

import com.ems.teachmate.curriculum.domain.model.Concept;
import java.time.Instant;
import java.util.UUID;

public record ConceptView(
    UUID id,
    UUID subjectId,
    UUID lessonId,
    String name,
    String description,
    int sortOrder,
    String status,
    Instant createdAt,
    Instant updatedAt) {
  public static ConceptView from(Concept concept) {
    return new ConceptView(
        concept.id(),
        concept.subjectId(),
        concept.topicId(),
        concept.name(),
        concept.description(),
        concept.sortOrder(),
        concept.status().name(),
        concept.createdAt(),
        concept.updatedAt());
  }
}
