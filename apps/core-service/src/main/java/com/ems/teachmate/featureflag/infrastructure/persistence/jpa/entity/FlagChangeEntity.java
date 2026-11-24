package com.ems.teachmate.featureflag.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.featureflag.domain.model.*;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.*;

@org.hibernate.annotations.Immutable
@Entity
@Table(name = "flag_changes", schema = "feature_flag")
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class FlagChangeEntity {
  @Id private UUID id;
  private UUID actorAccountId;

  @Enumerated(EnumType.STRING)
  private FeatureFlagChangeType changeType;

  private UUID flagId;

  @Enumerated(EnumType.STRING)
  private FlagEnvironment environment;

  private UUID tenantId;

  @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.JSON)
  @Column(columnDefinition = "jsonb")
  private String previousValue;

  @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.JSON)
  @Column(columnDefinition = "jsonb")
  private String newValue;

  private String reason;
  private Instant changedAt;
}
