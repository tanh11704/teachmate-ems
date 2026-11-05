package com.ems.teachmate.media.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.media.domain.model.MediaPurpose;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "media_assets", schema = "platform")
@Getter
@Setter
@NoArgsConstructor
public class MediaAssetEntity {
  @Id UUID id;

  @Column(name = "owner_account_id", nullable = false)
  UUID ownerAccountId;

  @Column(name = "workspace_id")
  UUID workspaceId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 40)
  MediaPurpose purpose;

  @Column(name = "object_key", nullable = false, unique = true, length = 512)
  String objectKey;

  @Column(name = "original_filename", nullable = false, length = 255)
  String originalFilename;

  @Column(name = "content_type", nullable = false, length = 100)
  String contentType;

  @Column(name = "size_bytes", nullable = false)
  long sizeBytes;

  @Column(name = "created_at", nullable = false)
  Instant createdAt;

  @Column(name = "deleted_at")
  Instant deletedAt;
}
