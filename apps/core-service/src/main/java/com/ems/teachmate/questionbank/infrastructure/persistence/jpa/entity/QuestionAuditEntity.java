package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.questionbank.domain.model.QuestionLifecycle;
import com.ems.teachmate.questionbank.domain.model.QuestionVisibility;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "question_audit", schema = "questionbank")
@Getter
@Setter
@NoArgsConstructor
public class QuestionAuditEntity {
  @Id private UUID id;

  @Column(name = "question_id", nullable = false)
  private UUID questionId;

  @Column(name = "workspace_id", nullable = false)
  private UUID workspaceId;

  @Column(name = "actor_id", nullable = false)
  private UUID actorId;

  @Column(nullable = false, length = 24)
  private String action;

  @Column(nullable = false)
  private int version;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private QuestionVisibility visibility;

  @Enumerated(EnumType.STRING)
  @Column(length = 16)
  private QuestionLifecycle lifecycle;

  @Enumerated(EnumType.STRING)
  @Column(name = "from_lifecycle", length = 16)
  private QuestionLifecycle fromLifecycle;

  @Enumerated(EnumType.STRING)
  @Column(name = "to_lifecycle", length = 16)
  private QuestionLifecycle toLifecycle;

  @Column(name = "previous_author_id")
  private UUID previousAuthorId;

  @Column(name = "new_author_id")
  private UUID newAuthorId;

  @Column(length = 500)
  private String reason;

  @Column(name = "author_membership_state", length = 24)
  private String authorMembershipState;

  @Column(length = 500)
  private String source;

  @Column(name = "source_document", length = 500)
  private String sourceDocument;

  @Column(name = "source_version", length = 200)
  private String sourceVersion;

  @Column(name = "source_exam", length = 500)
  private String sourceExam;

  @Column(name = "import_batch", length = 200)
  private String importBatch;

  @Column(name = "source_page")
  private Integer sourcePage;

  @Column(name = "occurred_at", nullable = false)
  private Instant occurredAt;
}
