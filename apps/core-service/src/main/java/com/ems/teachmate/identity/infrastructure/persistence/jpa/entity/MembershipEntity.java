package com.ems.teachmate.identity.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.identity.domain.model.MembershipStatus;
import com.ems.teachmate.identity.domain.model.Role;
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
@Table(name = "memberships", schema = "identity")
@Getter
@Setter
@NoArgsConstructor
public class MembershipEntity {
  @Id UUID id;

  @Column(name = "account_id", nullable = false)
  UUID accountId;

  @Column(name = "workspace_id", nullable = false)
  UUID workspaceId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 32)
  Role role;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  MembershipStatus status;

  @Column(name = "created_at", nullable = false)
  Instant createdAt;
}
