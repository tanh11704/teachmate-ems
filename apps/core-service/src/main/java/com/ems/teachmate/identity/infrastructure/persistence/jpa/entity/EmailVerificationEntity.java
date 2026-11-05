package com.ems.teachmate.identity.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.identity.domain.model.OnboardingIntent;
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
@Table(name = "email_verifications", schema = "identity")
@Getter
@Setter
@NoArgsConstructor
public class EmailVerificationEntity {
  @Id UUID id;

  @Column(name = "account_id", nullable = false)
  UUID accountId;

  @Column(name = "token_hash", nullable = false, unique = true, length = 64)
  String tokenHash;

  @Column(name = "password_hash", nullable = false, length = 255)
  String passwordHash;

  @Enumerated(EnumType.STRING)
  @Column(name = "intent", length = 16)
  OnboardingIntent intent;

  @Column(name = "expires_at", nullable = false)
  Instant expiresAt;

  @Column(name = "consumed_at")
  Instant consumedAt;

  @Column(name = "created_at", nullable = false)
  Instant createdAt;
}
