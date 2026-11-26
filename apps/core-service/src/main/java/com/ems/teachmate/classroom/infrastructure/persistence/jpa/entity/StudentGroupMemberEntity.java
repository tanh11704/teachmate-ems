package com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "student_group_members", schema = "classroom")
@Getter
@Setter
@NoArgsConstructor
public class StudentGroupMemberEntity {
  @Id
  @Column(name = "id")
  private UUID id;

  @Column(name = "workspace_id")
  private UUID workspaceId;

  @Column(name = "classroom_id")
  private UUID classroomId;

  @Column(name = "group_id")
  private UUID groupId;

  @Column(name = "enrollment_id")
  private UUID enrollmentId;

  @Column(name = "student_id")
  private UUID studentId;

  @Column(name = "added_by")
  private UUID addedBy;

  @Column(name = "added_at")
  private Instant addedAt;

  @Column(name = "removed_by")
  private UUID removedBy;

  @Column(name = "removed_at")
  private Instant removedAt;
}
