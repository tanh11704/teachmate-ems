package com.ems.teachmate.curriculum.application.query;

import java.util.List;
import java.util.UUID;

public record PlatformTaxonomyTreeView(int version, Summary subject, List<Chapter> chapters) {
  public record Summary(UUID id, String name, String gradeLevel, String framework, int version) {}

  public record Chapter(UUID id, String name, int sortOrder, List<Lesson> lessons) {}

  public record Lesson(UUID id, String name, int sortOrder, List<Concept> concepts) {}

  public record Concept(
      UUID id,
      String name,
      String description,
      int sortOrder,
      List<ConceptLink> prerequisites,
      List<ConceptLink> dependents) {}

  public record ConceptLink(UUID id, String name) {}
}
