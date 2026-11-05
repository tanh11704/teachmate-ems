package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.curriculum.domain.model.SubjectStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "subjects", schema = "curriculum")
@Getter
@Setter
@NoArgsConstructor
public class SubjectEntity {
  @Id private UUID id;

  @Column(name = "workspace_id", nullable = false)
  private UUID workspaceId;

  @Column(nullable = false, length = 160)
  private String name;

  @Column(name = "grade_level", nullable = false, length = 80)
  private String gradeLevel;

  @Column(length = 120)
  private String framework;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private SubjectStatus status;

  @Column(name = "created_by", nullable = false)
  private UUID createdBy;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;
}
