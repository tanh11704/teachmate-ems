package com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.assessment.domain.model.*;
import jakarta.persistence.*;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "assessment_assignment_recipients", schema = "assessment")
@Getter
@Setter
@NoArgsConstructor
@IdClass(AssessmentAssignmentRecipientEntity.Key.class)
public class AssessmentAssignmentRecipientEntity {
  @Id
  @Column(name = "workspace_id")
  private UUID workspaceId;

  @Id
  @Column(name = "assignment_id")
  private UUID assignmentId;

  @Column(name = "assessment_id")
  private UUID assessmentId;

  @Column(name = "enrollment_id")
  private UUID enrollmentId;

  @Id
  @Column(name = "student_id")
  private UUID studentId;

  @Column(name = "position")
  private int position;

  @Data
  @NoArgsConstructor
  @AllArgsConstructor
  public static class Key implements java.io.Serializable {
    private UUID workspaceId;
    private UUID assignmentId;
    private UUID studentId;
  }
}
