package com.ems.teachmate.identity.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.identity.domain.model.AccountMailKind;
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
@Table(name = "account_mail_dispatches", schema = "identity")
@Getter
@Setter
@NoArgsConstructor
public class AccountMailDispatchEntity {
  @Id UUID id;

  @Column(name = "account_id", nullable = false)
  UUID accountId;

  @Enumerated(EnumType.STRING)
  @Column(name = "kind", nullable = false, length = 32)
  AccountMailKind kind;

  @Column(name = "created_at", nullable = false)
  Instant createdAt;
}
