package com.ems.teachmate.identity.infrastructure.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "refresh_tokens", schema = "identity")
@Getter
@Setter
@NoArgsConstructor
public class RefreshTokenEntity {
  @Id UUID id;

  @Column(name = "family_id", nullable = false)
  UUID familyId;

  @Column(name = "account_id", nullable = false)
  UUID accountId;

  @Column(name = "token_hash", nullable = false, unique = true, length = 64)
  String tokenHash;

  @Column(name = "expires_at", nullable = false)
  Instant expiresAt;

  @Column(name = "used_at")
  Instant usedAt;

  @Column(name = "revoked_at")
  Instant revokedAt;

  @Column(name = "replaced_by")
  UUID replacedBy;

  @Column(name = "created_at", nullable = false)
  Instant createdAt;
}
