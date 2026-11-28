package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.questionbank.domain.model.ImportStatus;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "question_imports", schema = "questionbank")
@Getter
@Setter
@NoArgsConstructor
public class QuestionImportEntity {
  @Id UUID id;

  @Column(name = "workspace_id", nullable = false)
  UUID workspaceId;

  @Column(name = "owner_id", nullable = false)
  UUID ownerId;

  @Column(name = "file_name", nullable = false, length = 255)
  String fileName;

  @Column(name = "content_type", nullable = false, length = 120)
  String contentType;

  @Column(name = "object_key", nullable = false, length = 500)
  String objectKey;

  @Column(name = "request_key", nullable = false)
  UUID requestKey;

  @Column(name = "source_hash", nullable = false, length = 64)
  String sourceHash;

  @Column(name = "extractor_version", nullable = false, length = 120)
  String extractorVersion;

  @Column(name = "candidates", columnDefinition = "TEXT")
  String candidates;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  ImportStatus status;

  int attempts;

  @Column(name = "manual_retries")
  int manualRetries;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(columnDefinition = "jsonb")
  String checkpoint;

  @Column(name = "error_code")
  String errorCode;

  @Column(name = "lease_until")
  Instant leaseUntil;

  @Column(name = "page_count")
  Integer pageCount;

  String subject;

  @Column(name = "updated_at", nullable = false)
  Instant updatedAt;

  @Column(name = "completed_at")
  Instant completedAt;

  @Column(name = "source_purged_at")
  Instant sourcePurgedAt;

  @Column(name = "created_at", nullable = false)
  Instant createdAt;
}
