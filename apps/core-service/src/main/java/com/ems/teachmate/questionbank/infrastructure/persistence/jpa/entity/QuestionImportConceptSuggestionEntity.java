package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.questionbank.domain.model.ReviewMode;
import com.ems.teachmate.questionbank.domain.model.SuggestionOrigin;
import com.ems.teachmate.questionbank.domain.model.SuggestionStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.PartitionKey;

@Entity
@Table(name = "question_import_concept_suggestions", schema = "questionbank")
@Getter
@Setter
@NoArgsConstructor
public class QuestionImportConceptSuggestionEntity {
  @Id UUID id;

  @PartitionKey
  @Column(nullable = false, updatable = false)
  UUID workspaceId;

  @PartitionKey
  @Column(nullable = false, updatable = false)
  UUID importId;

  @Column(nullable = false, updatable = false)
  int candidateIndex;

  @Column(nullable = false, updatable = false)
  UUID conceptId;

  @Column(name = "curriculum_subject_id", updatable = false)
  UUID subjectId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, updatable = false, length = 16)
  SuggestionOrigin origin;

  @Column(updatable = false, precision = 4, scale = 3)
  BigDecimal confidence;

  @Column(updatable = false, length = 120)
  String modelVersion;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  SuggestionStatus status;

  @Column(name = "is_primary", nullable = false)
  boolean primary;

  UUID reviewedBy;

  Instant reviewedAt;

  @Enumerated(EnumType.STRING)
  @Column(length = 8)
  ReviewMode reviewMode;

  @Column(nullable = false, updatable = false)
  Instant createdAt;
}
