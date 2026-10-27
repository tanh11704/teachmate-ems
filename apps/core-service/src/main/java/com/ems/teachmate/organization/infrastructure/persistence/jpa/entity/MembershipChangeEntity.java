package com.ems.teachmate.organization.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.identity.domain.model.MembershipStatus;
import com.ems.teachmate.organization.domain.model.MembershipChangeType;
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
@Table(name = "membership_changes", schema = "organization")
@Getter
@Setter
@NoArgsConstructor
public class MembershipChangeEntity {
  @Id
  @Column(name = "id", nullable = false)
  UUID id;

  @Column(name = "workspace_id", nullable = false)
  UUID workspaceId;

  @Column(name = "membership_id", nullable = false)
  UUID membershipId;

  @Column(name = "target_account_id", nullable = false)
  UUID targetAccountId;

  @Column(name = "actor_account_id", nullable = false)
  UUID actorAccountId;

  @Enumerated(EnumType.STRING)
  @Column(name = "change_type", nullable = false, length = 16)
  MembershipChangeType changeType;

  @Column(name = "previous_role", nullable = false, length = 32)
  String previousRole;

  @Column(name = "new_role", nullable = false, length = 32)
  String newRole;

  @Enumerated(EnumType.STRING)
  @Column(name = "previous_status", nullable = false, length = 20)
  MembershipStatus previousStatus;

  @Enumerated(EnumType.STRING)
  @Column(name = "new_status", nullable = false, length = 20)
  MembershipStatus newStatus;

  @Column(name = "reason", nullable = false, length = 500)
  String reason;

  @Column(name = "changed_at", nullable = false)
  Instant changedAt;
}
