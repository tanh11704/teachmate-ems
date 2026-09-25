package com.ems.teachmate.media.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.media.infrastructure.persistence.jpa.entity.MediaAssetEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaMediaAssetRepository extends JpaRepository<MediaAssetEntity, UUID> {
  Optional<MediaAssetEntity> findByIdAndDeletedAtIsNull(UUID id);
}
