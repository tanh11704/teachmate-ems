package com.ems.teachmate.subscription.infrastructure.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "subscriptions", schema = "subscription")
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class SubscriptionEntity {
  @Id
  @Column(name = "id")
  private UUID id;

  @Column(name = "workspace_id")
  private UUID workspaceId;

  @Column(name = "subscriber_kind")
  private String subscriberKind;

  @Column(name = "plan_id")
  private UUID planId;

  @Column(name = "status")
  private String status;

  @Column(name = "term_starts_at")
  private Instant termStartsAt;

  @Column(name = "term_ends_at")
  private Instant termEndsAt;

  @Column(name = "ended_at")
  private Instant endedAt;

  @Column(name = "revision")
  private int revision;

  @Column(name = "created_by")
  private UUID createdBy;

  @Column(name = "created_at")
  private Instant createdAt;

  @Column(name = "updated_at")
  private Instant updatedAt;
}
