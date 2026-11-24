package com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.assessment.domain.model.*;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import lombok.*;

@Entity
@Table(name = "assessment_publications", schema = "assessment")
@Getter
@Setter
@NoArgsConstructor
public class AssessmentPublicationEntity {
  @Id
  @Column(name = "id")
  private UUID id;

  @Column(name = "workspace_id")
  private UUID workspaceId;

  @Column(name = "assessment_id")
  private UUID assessmentId;

  @Column(name = "revision_number")
  private int revisionNumber;

  @Column(name = "policy_version")
  private int policyVersion;

  @Column(name = "items_version")
  private int itemsVersion;

  @Column(name = "blueprint_version")
  private Integer blueprintVersion;

  @Column(name = "blueprint_generation_id")
  private UUID blueprintGenerationId;

  @Column(name = "title")
  private String title;

  @Enumerated(EnumType.STRING)
  @Column(name = "type")
  private AssessmentType type;

  @Column(name = "item_count")
  private int itemCount;

  @Column(name = "total_points")
  private BigDecimal totalPoints;

  @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.JSON)
  @Column(name = "warnings")
  private List<PolicyWarning> warnings;

  @Column(name = "published_by")
  private UUID publishedBy;

  @Column(name = "published_at")
  private Instant publishedAt;
}
