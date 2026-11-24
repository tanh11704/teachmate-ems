package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Embeddable
@Getter
@Setter
@NoArgsConstructor
public class QuestionConceptMappingEmbeddable {
  @Column(name = "concept_id", nullable = false)
  UUID conceptId;

  @Column(name = "is_primary", nullable = false)
  boolean primary;
}
