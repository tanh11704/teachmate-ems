package com.ems.teachmate.guardian.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.guardian.domain.model.*;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "link_invitations", schema = "guardian")
@Getter
@Setter
@NoArgsConstructor
public class GuardianInvitationEntity {
  @Id
  @Column(name = "id")
  private UUID id;

  @Column(name = "student_account_id")
  private UUID studentAccountId;

  @Column(name = "parent_email")
  private String parentEmail;

  @Enumerated(EnumType.STRING)
  @Column(name = "initiator_type")
  private InitiatorType initiatorType;

  @Column(name = "initiated_by")
  private UUID initiatedBy;

  @Column(name = "source_workspace_id")
  private UUID sourceWorkspaceId;

  @Column(name = "source_classroom_id")
  private UUID sourceClassroomId;

  @Column(name = "token_hash")
  private String tokenHash;

  @Column(name = "code_hash")
  private String codeHash;

  @Enumerated(EnumType.STRING)
  @Column(name = "status")
  private GuardianInvitationStatus status;

  @Column(name = "expires_at")
  private Instant expiresAt;

  @Column(name = "created_at")
  private Instant createdAt;

  @Column(name = "accepted_at")
  private Instant acceptedAt;

  @Column(name = "accepted_by")
  private UUID acceptedBy;

  @Column(name = "revoked_at")
  private Instant revokedAt;
}
