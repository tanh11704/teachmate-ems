package com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.assessment.domain.model.*;
import jakarta.persistence.*;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "assessment_assignment_concepts", schema = "assessment")
@Getter
@Setter
@NoArgsConstructor
@IdClass(AssessmentAssignmentConceptEntity.Key.class)
public class AssessmentAssignmentConceptEntity {
  @Id
  @Column(name = "workspace_id")
  private UUID workspaceId;

  @Id
  @Column(name = "assignment_id")
  private UUID assignmentId;

  @Id
  @Column(name = "concept_id")
  private UUID conceptId;

  @Column(name = "position")
  private int position;

  @Data
  @NoArgsConstructor
  @AllArgsConstructor
  public static class Key implements java.io.Serializable {
    private UUID workspaceId;
    private UUID assignmentId;
    private UUID conceptId;
  }
}
