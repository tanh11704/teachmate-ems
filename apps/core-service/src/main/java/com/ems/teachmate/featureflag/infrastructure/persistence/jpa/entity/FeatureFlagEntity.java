package com.ems.teachmate.featureflag.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.featureflag.domain.model.*;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "flags", schema = "feature_flag")
@lombok.Setter
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class FeatureFlagEntity {
  @Id private UUID id;
  private String key;
  private String name;
  private String description;
  private int revision;
  private UUID createdBy;
  private Instant createdAt;
}
