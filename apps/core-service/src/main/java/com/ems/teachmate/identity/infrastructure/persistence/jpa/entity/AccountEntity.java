package com.ems.teachmate.identity.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.identity.domain.model.AccountStatus;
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
@Table(name = "accounts", schema = "identity")
@Getter
@Setter
@NoArgsConstructor
public class AccountEntity {
  @Id UUID id;

  @Column(nullable = false, unique = true, length = 254)
  String email;

  @Column(name = "display_name", length = 100)
  String displayName;

  @Column(name = "password_hash", length = 255)
  String passwordHash;

  @Column(name = "google_subject", unique = true, length = 255)
  String googleSubject;

  @Column(name = "avatar_media_id")
  UUID avatarMediaId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  AccountStatus status;

  @Column(name = "email_verified_at")
  Instant emailVerifiedAt;

  @Column(name = "created_at", nullable = false)
  Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  Instant updatedAt;
}
