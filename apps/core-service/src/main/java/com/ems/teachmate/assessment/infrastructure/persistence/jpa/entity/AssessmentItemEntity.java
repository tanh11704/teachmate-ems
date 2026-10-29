package com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity;

import jakarta.persistence.*;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "assessment_items", schema = "assessment")
@IdClass(AssessmentItemEntity.Key.class)
@Getter
@Setter
@NoArgsConstructor
public class AssessmentItemEntity {
  @Id
  @Column(name = "workspace_id")
  private UUID workspaceId;

  @Id
  @Column(name = "assessment_id")
  private UUID assessmentId;

  @Id private int position;

  @Column(name = "question_id", nullable = false)
  private UUID questionId;

  @Column(name = "question_version", nullable = false)
  private int questionVersion;

  @Column(nullable = false, precision = 6, scale = 2)
  private BigDecimal points;

  @Column(name = "added_by", nullable = false)
  private UUID addedBy;

  @Column(name = "added_at", nullable = false)
  private Instant addedAt;

  @Data
  @NoArgsConstructor
  @AllArgsConstructor
  public static class Key implements Serializable {
    private UUID workspaceId;
    private UUID assessmentId;
    private int position;
  }
}
