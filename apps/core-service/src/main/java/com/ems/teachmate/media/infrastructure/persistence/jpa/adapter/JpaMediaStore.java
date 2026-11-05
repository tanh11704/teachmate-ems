package com.ems.teachmate.media.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.media.application.port.out.MediaStore;
import com.ems.teachmate.media.domain.model.MediaAsset;
import com.ems.teachmate.media.infrastructure.persistence.jpa.mapper.MediaAssetMapper;
import com.ems.teachmate.media.infrastructure.persistence.jpa.repository.JpaMediaAssetRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaMediaStore implements MediaStore {
  private final JpaMediaAssetRepository repository;
  private final MediaAssetMapper mapper;

  @Override
  public MediaAsset save(MediaAsset asset) {
    return mapper.toDomain(repository.save(mapper.toEntity(asset)));
  }

  @Override
  public Optional<MediaAsset> findActiveById(UUID id) {
    return repository.findByIdAndDeletedAtIsNull(id).map(mapper::toDomain);
  }

  @Override
  public void markDeleted(UUID id, Instant deletedAt) {
    repository
        .findByIdAndDeletedAtIsNull(id)
        .ifPresent(
            entity -> {
              entity.setDeletedAt(deletedAt);
              repository.save(entity);
            });
  }
}
