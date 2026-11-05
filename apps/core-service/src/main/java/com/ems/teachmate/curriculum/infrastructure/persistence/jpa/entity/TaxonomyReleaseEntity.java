package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

@Entity
@Table(name = "taxonomy_releases", schema = "curriculum")
@Immutable
@Getter
@NoArgsConstructor
public class TaxonomyReleaseEntity {
  @Id private UUID id;

  @Column(nullable = false)
  private int version;

  @Column(nullable = false, length = 500)
  private String note;

  @Column(name = "published_by", nullable = false)
  private UUID publishedBy;

  @Column(name = "published_at", nullable = false)
  private Instant publishedAt;
}
