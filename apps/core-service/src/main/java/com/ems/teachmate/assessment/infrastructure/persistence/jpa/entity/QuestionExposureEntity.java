package com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity;

import jakarta.persistence.*;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "question_exposures", schema = "assessment")
@IdClass(QuestionExposureEntity.Key.class)
@Getter
@Setter
@NoArgsConstructor
public class QuestionExposureEntity {
  @Id
  @Column(name = "workspace_id")
  private UUID workspaceId;

  @Id
  @Column(name = "attempt_id")
  private UUID attemptId;

  @Id
  @Column(name = "question_id")
  private UUID questionId;

  @Column(name = "student_account_id")
  private UUID studentAccountId;

  @Column(name = "exposed_at")
  private Instant exposedAt;

  private String outcome;

  @Column(name = "outcome_recorded_at")
  private Instant outcomeRecordedAt;

  @Data
  @NoArgsConstructor
  @AllArgsConstructor
  public static class Key implements Serializable {
    private UUID workspaceId;
    private UUID attemptId;
    private UUID questionId;
  }
}
