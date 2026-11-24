package com.ems.teachmate.identity.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.identity.domain.model.PlatformAdminActionType;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "platform_admin_actions", schema = "identity")
@Getter
@Setter
@NoArgsConstructor
public class PlatformAdminActionEntity {
  @Id
  @Column(name = "id")
  UUID id;

  @Column(name = "actor_account_id")
  UUID actorAccountId;

  @Enumerated(EnumType.STRING)
  @Column(name = "action_type")
  PlatformAdminActionType actionType;

  @Column(name = "target_account_id")
  UUID targetAccountId;

  @Column(name = "target_workspace_id")
  UUID targetWorkspaceId;

  @Column(name = "previous_status")
  String previousStatus;

  @Column(name = "new_status")
  String newStatus;

  @Column(name = "reason", length = 500)
  String reason;

  @Column(name = "correlation_id", length = 128)
  String correlationId;

  @Column(name = "occurred_at")
  Instant occurredAt;
}
