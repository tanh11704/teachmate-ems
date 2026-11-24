package com.ems.teachmate.questionbank.domain.model;

import java.util.Objects;
import java.util.UUID;

/** A curriculum concept the question assesses; the primary one is its main learning target. */
public record QuestionConceptMapping(UUID conceptId, boolean primary) {
  public QuestionConceptMapping {
    Objects.requireNonNull(conceptId);
  }
}
