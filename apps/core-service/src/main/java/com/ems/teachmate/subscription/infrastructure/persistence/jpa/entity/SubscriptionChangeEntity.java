package com.ems.teachmate.subscription.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.subscription.domain.model.SubscriptionChangeType;
import com.ems.teachmate.subscription.domain.model.SubscriptionStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "subscription_changes", schema = "subscription")
@Immutable
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class SubscriptionChangeEntity {
  @Id
  @Column(name = "id")
  private UUID id;

  @Column(name = "subscription_id")
  private UUID subscriptionId;

  @Column(name = "workspace_id")
  private UUID workspaceId;

  @Column(name = "actor_account_id")
  private UUID actorAccountId;

  @Enumerated(EnumType.STRING)
  @Column(name = "change_type")
  private SubscriptionChangeType changeType;

  @Enumerated(EnumType.STRING)
  @Column(name = "from_status")
  private SubscriptionStatus fromStatus;

  @Enumerated(EnumType.STRING)
  @Column(name = "to_status")
  private SubscriptionStatus toStatus;

  @Column(name = "reason")
  private String reason;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "previous_value", columnDefinition = "jsonb")
  private String previousValue;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "new_value", columnDefinition = "jsonb")
  private String newValue;

  @Column(name = "changed_at")
  private Instant changedAt;
}
