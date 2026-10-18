package com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity;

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

  @Column(name = "workspace_id", nullable = false)
  private UUID workspaceId;

  @Column(nullable = false, length = 160)
  private String title;

  @Column(name = "current_version", nullable = false)
  private int currentVersion;
}
