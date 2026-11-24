package com.ems.teachmate.subscription.infrastructure.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

@Entity
@Immutable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(schema = "subscription", name = "active_student_snapshots")
public class ActiveStudentSnapshotEntity {
  @Id private UUID id;

  @Column(name = "workspace_id")
  private UUID workspaceId;

  @Column(name = "cycle_month")
  private LocalDate cycleMonth;

  private int revision;

  @Column(name = "rule_version")
  private short ruleVersion;

  @Column(name = "student_count")
  private int studentCount;

  @Column(name = "computed_at")
  private Instant computedAt;

  private String reason;

  @Column(name = "created_by")
  private UUID createdBy;
}
