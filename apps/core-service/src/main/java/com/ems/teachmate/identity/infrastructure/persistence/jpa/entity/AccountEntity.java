package com.ems.teachmate.identity.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.identity.domain.model.Workspace;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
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

  @Column(nullable = false, length = 254)
  String email;

  @Column(name = "password_hash", length = 100)
  String passwordHash;

  @Column(name = "google_subject", unique = true, length = 255)
  String googleSubject;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  Workspace workspace;
}
