package com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.classroom.domain.model.EnrollmentStatus;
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
@Table(name = "enrollments", schema = "classroom")
@Getter
@Setter
@NoArgsConstructor
public class EnrollmentEntity {
  @Id private UUID id;

  @Column(name = "workspace_id", nullable = false)
  private UUID workspaceId;

  @Column(name = "classroom_id", nullable = false)
  private UUID classroomId;

  @Column(name = "student_id", nullable = false)
  private UUID studentId;

  @Column(nullable = false, length = 16)
  @Enumerated(EnumType.STRING)
  private EnrollmentStatus status;

  @Column(name = "status_changed_at")
  private Instant statusChangedAt;

  @Column(name = "status_changed_by")
  private UUID statusChangedBy;

  @Column(name = "joined_at", nullable = false, updatable = false)
  private Instant joinedAt;
}
