package com.ems.teachmate.questionbank.application.port.out;

import com.ems.teachmate.questionbank.domain.model.ImportStatus;
import com.ems.teachmate.questionbank.domain.model.QuestionImport;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface QuestionImportStore {
  boolean tryPurgeLock();

  List<UUID> purgeCandidates(Instant completed, Instant failed, Instant review);

  Optional<QuestionImport> findByRequestKey(UUID workspaceId, UUID ownerId, UUID requestKey);

  QuestionImport save(QuestionImport batch);

  Optional<QuestionImport> find(UUID workspaceId, UUID ownerId, UUID id, boolean forUpdate);

  void lockOwner(UUID ownerId);

  long activeCount(UUID workspaceId, UUID ownerId);

  List<QuestionImport> list(UUID workspaceId, UUID ownerId, ImportStatus status, int page);

  List<UUID> queued(int limit);

  List<UUID> expired(Instant now);

  Optional<QuestionImport> lockInternal(UUID id);

  Optional<QuestionImport> claim(UUID id, Instant now);
}
