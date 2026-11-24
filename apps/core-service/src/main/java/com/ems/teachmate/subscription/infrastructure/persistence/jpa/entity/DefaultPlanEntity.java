package com.ems.teachmate.subscription.infrastructure.persistence.jpa.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "default_plans", schema = "subscription")
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class DefaultPlanEntity {
  @Id private String subscriberKind;
  private UUID planId;
  private UUID updatedBy;
  private Instant updatedAt;
}
