package com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity;

import jakarta.persistence.*;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "assessment_publication_items", schema = "assessment")
@IdClass(AssessmentPublicationItemEntity.Key.class)
@Getter
@Setter
@NoArgsConstructor
public class AssessmentPublicationItemEntity {
  @Id
  @Column(name = "workspace_id")
  private UUID workspaceId;

  @Id
  @Column(name = "publication_id")
  private UUID publicationId;

  @Id private int position;

  @Column(name = "question_id", nullable = false)
  private UUID questionId;

  @Column(name = "question_version", nullable = false)
  private int questionVersion;

  @Column(nullable = false, precision = 6, scale = 2)
  private BigDecimal points;

  @Data
  @NoArgsConstructor
  @AllArgsConstructor
  public static class Key implements Serializable {
    private UUID workspaceId;
    private UUID publicationId;
    private int position;
  }
}
