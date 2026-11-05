package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "question_deletions", schema = "questionbank")
@Getter
@Setter
@NoArgsConstructor
public class QuestionDeletionEntity {
  @Id
  @Column(name = "question_id")
  private UUID questionId;

  @Column(name = "workspace_id", nullable = false)
  private UUID workspaceId;

  @Column(name = "actor_id", nullable = false)
  private UUID actorId;

  @Column(name = "deleted_at", nullable = false)
  private Instant deletedAt;

  @Column(name = "last_version", nullable = false)
  private int lastVersion;

  @Column(name = "correlation_id")
  private String correlationId;
}
