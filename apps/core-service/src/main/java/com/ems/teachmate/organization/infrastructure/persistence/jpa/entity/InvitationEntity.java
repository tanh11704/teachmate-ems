package com.ems.teachmate.organization.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.organization.domain.model.InvitationStatus;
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
@Table(name = "invitations", schema = "organization")
@Getter
@Setter
@NoArgsConstructor
public class InvitationEntity {
  @Id UUID id;

  @Column(name = "workspace_id", nullable = false)
  UUID workspaceId;

  @Column(nullable = false, length = 254)
  String email;

  @Column(nullable = false, length = 32)
  String role;

  @Column(name = "invited_by", nullable = false)
  UUID invitedBy;

  @Column(name = "token_hash", nullable = false, length = 64)
  String tokenHash;

  @Column(name = "code_hash", nullable = false, length = 64)
  String codeHash;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  InvitationStatus status;

  @Column(name = "expires_at", nullable = false)
  Instant expiresAt;

  @Column(name = "created_at", nullable = false)
  Instant createdAt;

  @Column(name = "accepted_at")
  Instant acceptedAt;

  @Column(name = "revoked_at")
  Instant revokedAt;
}
