package com.ems.teachmate.curriculum.application.port.out;

import com.ems.teachmate.curriculum.application.command.TaxonomySeedFile;
import com.ems.teachmate.curriculum.domain.model.CurriculumNodeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Permanent keys belong exclusively to the shared platform taxonomy. */
public interface TaxonomySeedStore {
  void lockSeeding();

  Optional<UUID> findNodeId(String key);

  void append(String key, CurriculumNodeType type, UUID nodeId, TaxonomySeedFile file, Instant now);
}
