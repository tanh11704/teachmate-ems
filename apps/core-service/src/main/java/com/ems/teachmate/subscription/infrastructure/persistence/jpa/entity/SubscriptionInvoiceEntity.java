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
@Table(name = "subscription_invoices", schema = "subscription")
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class SubscriptionInvoiceEntity {
  @Id
  @Column(name = "id")
  private UUID id;

  @Column(name = "subscription_id")
  private UUID subscriptionId;

  @Column(name = "period_starts_at")
  private Instant periodStartsAt;

  @Column(name = "period_ends_at")
  private Instant periodEndsAt;

  @Column(name = "status")
  private String status;

  @Column(name = "amount_vnd")
  private Long amountVnd;

  @Column(name = "payment_reference")
  private String paymentReference;

  @Column(name = "note")
  private String note;

  @Column(name = "recorded_by")
  private UUID recordedBy;

  @Column(name = "recorded_at")
  private Instant recordedAt;

  @Column(name = "created_at")
  private Instant createdAt;
}
