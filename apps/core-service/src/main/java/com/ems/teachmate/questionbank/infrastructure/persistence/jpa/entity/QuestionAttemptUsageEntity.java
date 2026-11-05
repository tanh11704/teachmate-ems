package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity;

import jakarta.persistence.*;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "question_attempt_usage", schema = "questionbank")
@IdClass(QuestionAttemptUsageEntity.Key.class)
@Getter
@Setter
@NoArgsConstructor
public class QuestionAttemptUsageEntity {
  @Id
  @Column(name = "workspace_id", nullable = false)
  private UUID workspaceId;

  @Id
  @Column(name = "attempt_id", nullable = false)
  private UUID attemptId;

  @Id
  @Column(name = "question_id", nullable = false)
  private UUID questionId;

  @Column(name = "assessment_id", nullable = false)
  private UUID assessmentId;

  @Column(name = "version", nullable = false)
  private int version;

  @Column(name = "recorded_at", nullable = false, insertable = false, updatable = false)
  private Instant recordedAt;

  @Getter
  @Setter
  @NoArgsConstructor
  @AllArgsConstructor
  @EqualsAndHashCode
  public static class Key implements Serializable {
    private UUID workspaceId;
    private UUID attemptId;
    private UUID questionId;
  }
}
