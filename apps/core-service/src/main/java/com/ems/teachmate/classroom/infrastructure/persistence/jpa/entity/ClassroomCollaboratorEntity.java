package com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.classroom.domain.model.CollaboratorRole;
import com.ems.teachmate.classroom.domain.model.CollaboratorStatus;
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
@Table(name = "collaborators", schema = "classroom")
@Getter
@Setter
@NoArgsConstructor
public class ClassroomCollaboratorEntity {
  @Id
  @Column(name = "id")
  private UUID id;

  @Column(name = "workspace_id")
  private UUID workspaceId;

  @Column(name = "classroom_id")
  private UUID classroomId;

  @Column(name = "account_id")
  private UUID accountId;

  @Enumerated(EnumType.STRING)
  @Column(name = "role")
  private CollaboratorRole role;

  @Enumerated(EnumType.STRING)
  @Column(name = "status")
  private CollaboratorStatus status;

  @Column(name = "invited_by")
  private UUID invitedBy;

  @Column(name = "invited_at")
  private Instant invitedAt;

  @Column(name = "expires_at")
  private Instant expiresAt;

  @Column(name = "responded_at")
  private Instant respondedAt;

  @Column(name = "revoked_at")
  private Instant revokedAt;

  @Column(name = "revoked_by")
  private UUID revokedBy;
}
