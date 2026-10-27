package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity;

import jakarta.persistence.*;
import java.io.Serializable;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "question_publications", schema = "questionbank")
@IdClass(QuestionPublicationEntity.Key.class)
@Getter
@Setter
@NoArgsConstructor
public class QuestionPublicationEntity {
  @Id
  @Column(name = "workspace_id", nullable = false)
  private UUID workspaceId;

  @Id
  @Column(name = "assessment_id", nullable = false)
  private UUID assessmentId;

  @Id
  @Column(name = "question_id", nullable = false)
  private UUID questionId;

  @Column(name = "version", nullable = false)
  private int version;

  @Getter
  @Setter
  @NoArgsConstructor
  @AllArgsConstructor
  @EqualsAndHashCode
  public static class Key implements Serializable {
    private UUID workspaceId;
    private UUID assessmentId;
    private UUID questionId;
  }
}
