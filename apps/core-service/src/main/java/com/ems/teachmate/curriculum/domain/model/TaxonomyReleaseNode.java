package com.ems.teachmate.curriculum.domain.model;

import java.util.Objects;
import java.util.UUID;

public record TaxonomyReleaseNode(
    UUID releaseId,
    UUID nodeId,
    CurriculumNodeType nodeType,
    UUID subjectId,
    UUID parentId,
    String name,
    String description,
    String gradeLevel,
    String framework,
    TaxonomyNodeStatus status,
    int sortOrder) {
  public TaxonomyReleaseNode {
    Objects.requireNonNull(releaseId, "releaseId");
    Objects.requireNonNull(nodeId, "nodeId");
    Objects.requireNonNull(nodeType, "nodeType");
    Objects.requireNonNull(subjectId, "subjectId");
    Objects.requireNonNull(name, "name");
    Objects.requireNonNull(status, "status");
  }
}
