package com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity;

import jakarta.persistence.*;
import java.io.Serializable;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "question_selection_decision_items", schema = "assessment")
@IdClass(SelectionDecisionItemEntity.Key.class)
@Getter
@Setter
@NoArgsConstructor
public class SelectionDecisionItemEntity {
  @Id
  @Column(name = "decision_id")
  private UUID decisionId;

  @Id private int position;

  @Column(name = "question_id")
  private UUID questionId;

  private String reason;

  @Data
  @NoArgsConstructor
  @AllArgsConstructor
  public static class Key implements Serializable {
    private UUID decisionId;
    private int position;
  }
}
