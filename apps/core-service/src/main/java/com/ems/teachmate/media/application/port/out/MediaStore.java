package com.ems.teachmate.media.application.port.out;

import com.ems.teachmate.media.domain.model.MediaAsset;
import java.util.Optional;
import java.util.UUID;

public interface MediaStore {
  MediaAsset save(MediaAsset asset);

  Optional<MediaAsset> findActiveById(UUID id);

  void markDeleted(UUID id, java.time.Instant deletedAt);
}
