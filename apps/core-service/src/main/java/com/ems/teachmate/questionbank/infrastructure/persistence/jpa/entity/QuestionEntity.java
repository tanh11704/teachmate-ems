package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.questionbank.domain.model.CognitiveLevel;
import com.ems.teachmate.questionbank.domain.model.QuestionLifecycle;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import com.ems.teachmate.questionbank.domain.model.QuestionVisibility;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "questions", schema = "questionbank")
@Getter
@Setter
@NoArgsConstructor
public class QuestionEntity {
  @Id UUID id;

  @Column(name = "workspace_id", nullable = false)
  UUID workspaceId;

  @Column(name = "author_id", nullable = false)
  UUID authorId;

  @Column(nullable = false, columnDefinition = "TEXT")
  String content;

  @Enumerated(EnumType.STRING)
  @Column(name = "question_type", nullable = false, length = 32)
  QuestionType type;

  @ElementCollection(fetch = FetchType.EAGER)
  @CollectionTable(
      name = "question_answer_items",
      schema = "questionbank",
      joinColumns = @JoinColumn(name = "question_id"))
  @OrderColumn(name = "sort_order")
  List<AnswerItemEmbeddable> answerItems = new ArrayList<>();

  @Column(name = "short_answer", length = 4)
  String shortAnswer;

  @Column(name = "short_answer_max_length")
  Integer shortAnswerMaxLength;

  @Column(name = "grading_guide", columnDefinition = "TEXT")
  String gradingGuide;

  @Column(nullable = false, length = 120)
  String subject;

  @Column(name = "expected_time_seconds", nullable = false)
  int expectedTimeSeconds;

  @Enumerated(EnumType.STRING)
  @Column(name = "cognitive_level", nullable = false, length = 16)
  CognitiveLevel cognitiveLevel;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  QuestionLifecycle lifecycle;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  QuestionVisibility visibility;

  @Column(length = 500)
  String source;

  @Column(name = "source_document", length = 500)
  String sourceDocument;

  @Column(name = "source_version", length = 200)
  String sourceVersion;

  @Column(name = "source_exam", length = 500)
  String sourceExam;

  @Column(name = "import_batch", length = 200)
  String importBatch;

  @Column(name = "source_page")
  Integer sourcePage;

  @Column(nullable = false)
  int version;

  @ElementCollection(fetch = FetchType.EAGER)
  @CollectionTable(
      name = "question_concepts",
      schema = "questionbank",
      joinColumns = @JoinColumn(name = "question_id"))
  @Column(name = "concept", nullable = false, length = 120)
  List<String> concepts = new ArrayList<>();

  @ElementCollection(fetch = FetchType.EAGER)
  @CollectionTable(
      name = "question_concept_mappings",
      schema = "questionbank",
      joinColumns = @JoinColumn(name = "question_id"))
  List<QuestionConceptMappingEmbeddable> conceptMappings = new ArrayList<>();

  @Column(name = "created_at", nullable = false)
  Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  Instant updatedAt;
}
