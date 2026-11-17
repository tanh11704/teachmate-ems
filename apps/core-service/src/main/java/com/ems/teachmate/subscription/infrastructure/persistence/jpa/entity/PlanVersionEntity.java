package com.ems.teachmate.subscription.infrastructure.persistence.jpa.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Immutable;

@Entity
@Table(name = "plan_versions", schema = "subscription")
@Immutable
@Getter
@Setter
@NoArgsConstructor
public class PlanVersionEntity {
  @Id private UUID id;

  @Column(name = "plan_id")
  private UUID planId;

  private int version;
  private Instant effectiveFrom;
  private String changeNote;
  private UUID createdBy;
  private Instant createdAt;

  @ElementCollection
  @CollectionTable(
      name = "plan_version_features",
      schema = "subscription",
      joinColumns = @JoinColumn(name = "plan_version_id"))
  @Column(name = "feature_code")
  private Set<String> enabledFeatures;

  @ElementCollection
  @CollectionTable(
      name = "plan_version_quotas",
      schema = "subscription",
      joinColumns = @JoinColumn(name = "plan_version_id"))
  private Set<PlanVersionQuotaEmbeddable> quotas;
}
