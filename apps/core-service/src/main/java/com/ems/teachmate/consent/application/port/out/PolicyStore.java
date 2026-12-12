package com.ems.teachmate.consent.application.port.out;

import com.ems.teachmate.consent.domain.model.ProcessingPolicy;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface PolicyStore {
  boolean hasPublished();

  Optional<ProcessingPolicy> published(String jurisdiction);

  Optional<ProcessingPolicy> find(UUID id);

  void lockJurisdiction(String jurisdiction);

  boolean insert(ProcessingPolicy draft);

  void updateDraft(ProcessingPolicy draft);

  void deleteDraft(UUID id);

  boolean hasPublishedVersionAtLeast(String jurisdiction, int version);

  void publish(ProcessingPolicy draft, String approvalReference, UUID publisher, Instant now);
}
