package com.ems.teachmate.featureflag.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.featureflag.domain.model.*;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "flag_rules", schema = "feature_flag")
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class FlagRuleEntity {
  @Id private UUID id;
  private UUID flagId;

  @Enumerated(EnumType.STRING)
  private FlagEnvironment environment;

  private UUID tenantId;
  private boolean enabled;
  private UUID updatedBy;
  private Instant updatedAt;
}
