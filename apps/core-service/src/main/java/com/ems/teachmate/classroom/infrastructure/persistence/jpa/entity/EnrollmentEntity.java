package com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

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
  private String status;

  @Generated(event = EventType.INSERT)
  @Column(name = "joined_at", nullable = false, insertable = false, updatable = false)
  private Instant joinedAt;
}
