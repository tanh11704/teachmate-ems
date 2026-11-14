package com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "blueprint_generations", schema = "assessment")
@Getter
@Setter
@NoArgsConstructor
public class BlueprintGenerationEntity {
  @Id
  @Column(name = "id")
  private UUID id;

  @Column(name = "workspace_id")
  private UUID workspaceId;

  @Column(name = "assessment_id")
  private UUID assessmentId;

  @Column(name = "blueprint_version")
  private int blueprintVersion;

  @Column(name = "seed")
  private long seed;

  @Column(name = "seed_source")
  private String seedSource;

  @Column(name = "algorithm")
  private String algorithm;

  @Column(name = "status")
  private String status;

  @Column(name = "requested_count")
  private int requestedCount;

  @Column(name = "selected_count")
  private int selectedCount;

  @Column(name = "shortfall")
  private int shortfall;

  @Column(name = "candidate_fingerprint", columnDefinition = "char(64)", length = 64)
  @org.hibernate.annotations.JdbcTypeCode(java.sql.Types.CHAR)
  private String candidateFingerprint;

  @Column(name = "base_items_version")
  private int baseItemsVersion;

  @Column(name = "result_items_version")
  private Integer resultItemsVersion;

  @Column(name = "generated_by")
  private UUID generatedBy;

  @Column(name = "generated_at")
  private Instant generatedAt;
}
