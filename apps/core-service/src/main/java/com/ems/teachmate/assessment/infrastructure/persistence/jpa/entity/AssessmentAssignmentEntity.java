package com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.assessment.domain.model.*;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "assessment_assignments", schema = "assessment")
@Getter
@Setter
@NoArgsConstructor
public class AssessmentAssignmentEntity {
  @Id
  @Column(name = "id")
  private UUID id;

  @Column(name = "workspace_id")
  private UUID workspaceId;

  @Column(name = "assessment_id")
  private UUID assessmentId;

  @Column(name = "publication_id")
  private UUID publicationId;

  @Column(name = "classroom_id")
  private UUID classroomId;

  @Enumerated(EnumType.STRING)
  @Column(name = "kind")
  private AssignmentKind kind;

  @Enumerated(EnumType.STRING)
  @Column(name = "target_type")
  private AssignmentTargetType targetType;

  @Column(name = "group_label")
  private String groupLabel;

  @Column(name = "opens_at")
  private Instant opensAt;

  @Column(name = "closes_at")
  private Instant closesAt;

  @Column(name = "recipient_count")
  private int recipientCount;

  @Column(name = "concepts_confirmed_by")
  private UUID conceptsConfirmedBy;

  @Column(name = "concepts_confirmed_at")
  private Instant conceptsConfirmedAt;

  @Column(name = "assigned_by")
  private UUID assignedBy;

  @Column(name = "assigned_at")
  private Instant assignedAt;
}
