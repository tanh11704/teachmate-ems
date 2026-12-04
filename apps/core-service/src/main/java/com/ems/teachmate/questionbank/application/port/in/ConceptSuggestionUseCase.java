package com.ems.teachmate.questionbank.application.port.in;

import com.ems.teachmate.questionbank.application.query.ConceptSuggestionQueueView;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;

public interface ConceptSuggestionUseCase {
  int MAX_CONFIRMATION_IDS = 100;

  ConceptSuggestionQueueView queue(TenantContext tenant, UUID importId);

  ConceptSuggestionQueueView generate(
      TenantContext tenant, UUID importId, UUID subjectId, boolean platform);

  ConfirmConceptSuggestionsResult confirm(
      TenantContext tenant, UUID importId, List<UUID> suggestionIds);

  ConceptSuggestionQueueView reviewCandidate(
      TenantContext tenant,
      UUID importId,
      int candidateIndex,
      List<UUID> conceptIds,
      UUID primaryConceptId);

  enum ConfirmationResult {
    CONFIRMED,
    SKIPPED_LOW_CONFIDENCE,
    SKIPPED_LOCKED,
    SKIPPED_NOT_PENDING,
    SKIPPED_UNAVAILABLE,
    NOT_FOUND
  }

  record Confirmation(UUID suggestionId, Integer candidateIndex, ConfirmationResult result) {}

  record ConfirmConceptSuggestionsResult(
      List<Confirmation> results, ConceptSuggestionQueueView queue) {}
}
