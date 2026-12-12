package com.ems.teachmate.curriculum.domain.model;

import java.util.Objects;
import java.util.UUID;

/** A directed edge between concept IDs within a taxonomy snapshot. */
public record TaxonomyPrerequisite(UUID prerequisiteId, UUID conceptId) {
  public TaxonomyPrerequisite {
    Objects.requireNonNull(prerequisiteId, "prerequisiteId");
    Objects.requireNonNull(conceptId, "conceptId");
    if (prerequisiteId.equals(conceptId))
      throw new IllegalArgumentException("Prerequisite endpoints must differ");
  }
}
