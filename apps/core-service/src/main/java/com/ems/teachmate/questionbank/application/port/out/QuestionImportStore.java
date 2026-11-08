package com.ems.teachmate.questionbank.application.port.out;

import com.ems.teachmate.questionbank.domain.model.QuestionImport;
import java.util.Optional;
import java.util.UUID;

public interface QuestionImportStore {
  Optional<QuestionImport> findByRequestKey(UUID workspaceId, UUID ownerId, UUID requestKey);

  QuestionImport save(QuestionImport batch);

  Optional<QuestionImport> find(UUID workspaceId, UUID ownerId, UUID id, boolean forUpdate);

  void lockOwner(UUID ownerId);

  long activeCount(UUID workspaceId, UUID ownerId);

  java.util.List<QuestionImport> list(
      UUID workspaceId,
      UUID ownerId,
      com.ems.teachmate.questionbank.domain.model.ImportStatus status,
      int page);

  java.util.List<UUID> queued(int limit);

  java.util.List<UUID> expired(java.time.Instant now);

  Optional<QuestionImport> lockInternal(UUID id);

  Optional<QuestionImport> claim(UUID id, java.time.Instant now);
}
