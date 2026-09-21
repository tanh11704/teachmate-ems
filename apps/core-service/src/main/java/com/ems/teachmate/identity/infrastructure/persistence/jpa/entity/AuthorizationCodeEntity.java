package com.ems.teachmate.identity.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.identity.domain.model.Portal;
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
@Table(name = "authorization_codes", schema = "identity")
@Getter
@Setter
@NoArgsConstructor
public class AuthorizationCodeEntity {
  @Id UUID id;

  @Column(name = "code_hash", nullable = false, unique = true, length = 64)
  String codeHash;

  @Column(name = "account_id", nullable = false)
  UUID accountId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  Portal portal;

  @Column(name = "redirect_uri", nullable = false, length = 512)
  String redirectUri;

  @Column(name = "expires_at", nullable = false)
  Instant expiresAt;

  @Column(name = "created_at", nullable = false)
  Instant createdAt;
}
