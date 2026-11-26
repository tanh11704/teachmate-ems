package com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "student_groups", schema = "classroom")
@Getter
@Setter
@NoArgsConstructor
public class StudentGroupEntity {
  @Id
  @Column(name = "id")
  private UUID id;

  @Column(name = "workspace_id")
  private UUID workspaceId;

  @Column(name = "classroom_id")
  private UUID classroomId;

  @Column(name = "name")
  private String name;

  @Column(name = "created_by")
  private UUID createdBy;

  @Column(name = "updated_by")
  private UUID updatedBy;

  @Column(name = "created_at")
  private Instant createdAt;

  @Column(name = "updated_at")
  private Instant updatedAt;
}
