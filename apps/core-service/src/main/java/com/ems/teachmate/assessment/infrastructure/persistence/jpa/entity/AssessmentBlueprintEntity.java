package com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity;

import jakarta.persistence.*;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "assessment_blueprints", schema = "assessment")
@Getter
@Setter
@NoArgsConstructor
@IdClass(AssessmentBlueprintEntity.Key.class)
public class AssessmentBlueprintEntity {
  @Id
  @Column(name = "workspace_id")
  private UUID workspaceId;

  @Id
  @Column(name = "assessment_id")
  private UUID assessmentId;

  @Id
  @Column(name = "version")
  private int version;

  @Column(name = "points_per_item", precision = 6, scale = 2)
  private BigDecimal pointsPerItem;

  @Column(name = "total_question_count")
  private int totalQuestionCount;

  @Column(name = "created_by")
  private UUID createdBy;

  @Column(name = "created_at")
  private Instant createdAt;

  @Data
  @NoArgsConstructor
  @AllArgsConstructor
  public static class Key implements Serializable {
    private UUID workspaceId;
    private UUID assessmentId;
    private int version;
  }
}
