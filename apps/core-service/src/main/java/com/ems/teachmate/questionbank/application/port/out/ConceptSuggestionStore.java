package com.ems.teachmate.questionbank.application.port.out;

import com.ems.teachmate.questionbank.domain.model.ConceptSuggestion;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ConceptSuggestionStore {
  /** Live queue rows; replaced and rejected suggestions are accessible by ID. */
  List<ConceptSuggestion> forImport(UUID workspaceId, UUID importId);

  void saveAll(List<ConceptSuggestion> suggestions);

  List<ConceptSuggestion> findByIds(UUID workspaceId, UUID importId, Collection<UUID> ids);
}
