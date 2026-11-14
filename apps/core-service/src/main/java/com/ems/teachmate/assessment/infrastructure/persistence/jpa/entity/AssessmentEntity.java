package com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.assessment.domain.model.AssessmentStatus;
import com.ems.teachmate.assessment.domain.model.AssessmentType;
import jakarta.persistence.*;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "assessments", schema = "assessment")
@Getter
@Setter
@NoArgsConstructor
public class AssessmentEntity {
  @Id private UUID id;

  @Column(name = "blueprint_version", nullable = false)
  private int blueprintVersion;

  @Column(name = "items_version", nullable = false)
  private int itemsVersion;

  @Column(name = "workspace_id", nullable = false)
  private UUID workspaceId;

  @Column(nullable = false, length = 160)
  private String title;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 32)
  private AssessmentType type;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 32)
  private AssessmentStatus status;

  @Column(name = "owner_id", nullable = false)
  private UUID ownerId;

  @Column(name = "current_version", nullable = false)
  private int currentVersion;
}
