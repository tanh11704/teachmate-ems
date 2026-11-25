package com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.classroom.domain.model.ClassroomStatus;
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
import org.hibernate.annotations.DynamicUpdate;

@Entity
@DynamicUpdate
@Table(name = "classrooms", schema = "classroom")
@Getter
@Setter
@NoArgsConstructor
public class ClassroomEntity {
  @Id private UUID id;

  @Column(name = "workspace_id", nullable = false)
  private UUID workspaceId;

  @Column(name = "created_by", nullable = false)
  private UUID createdBy;

  @Column(nullable = false, length = 160)
  private String name;

  @Column(nullable = false, length = 120)
  private String subject;

  @Column(name = "grade_level", length = 80)
  private String gradeLevel;

  @Column(name = "academic_year", length = 9)
  private String academicYear;

  @Column(name = "join_code", nullable = false, unique = true, length = 8)
  private String joinCode;

  // Enrollment policy is server-managed; classroom metadata saves must preserve it.
  @Column(name = "capacity")
  private Integer capacity;

  @Column(name = "join_code_expires_at")
  private Instant joinCodeExpiresAt;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private ClassroomStatus status;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  @Column(name = "archived_at")
  private Instant archivedAt;
}
