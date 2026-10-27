package com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.classroom.domain.model.EnrollmentStatus;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "enrollment_periods", schema = "classroom")
@Getter
@Setter
@NoArgsConstructor
public class EnrollmentPeriodEntity {
  @Id private UUID id;

  @Column(name = "workspace_id", nullable = false)
  private UUID workspaceId;

  @Column(name = "enrollment_id", nullable = false)
  private UUID enrollmentId;

  @Column(name = "started_at", nullable = false, updatable = false)
  private Instant startedAt;

  @Column(name = "started_by", updatable = false)
  private UUID startedBy;

  @Column(name = "ended_at")
  private Instant endedAt;

  @Column(name = "end_status", length = 16)
  @Enumerated(EnumType.STRING)
  private EnrollmentStatus endStatus;

  @Column(name = "ended_by")
  private UUID endedBy;
}
