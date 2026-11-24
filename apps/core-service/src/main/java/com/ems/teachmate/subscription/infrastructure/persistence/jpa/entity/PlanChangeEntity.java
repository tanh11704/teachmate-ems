package com.ems.teachmate.subscription.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.subscription.domain.model.PlanChangeType;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "plan_changes", schema = "subscription")
@Immutable
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class PlanChangeEntity {
  @Id private UUID id;
  private UUID actorAccountId;

  @Enumerated(EnumType.STRING)
  private PlanChangeType changeType;

  private UUID planId;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(columnDefinition = "jsonb")
  private String previousValue;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(columnDefinition = "jsonb")
  private String newValue;

  private Instant changedAt;
}
