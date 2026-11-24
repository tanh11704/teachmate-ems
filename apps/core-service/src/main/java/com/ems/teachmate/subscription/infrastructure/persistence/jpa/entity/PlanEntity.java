package com.ems.teachmate.subscription.infrastructure.persistence.jpa.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "plans", schema = "subscription")
@Getter
@Setter
@NoArgsConstructor
public class PlanEntity {
  @Id private UUID id;
  private String code;
  private String name;
  private String audience;
  private Instant createdAt;

  @OneToMany(cascade = {CascadeType.PERSIST, CascadeType.MERGE})
  @JoinColumn(name = "plan_id", insertable = false, updatable = false)
  private Set<PlanVersionEntity> versions = new HashSet<>();
}
