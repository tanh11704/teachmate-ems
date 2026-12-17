package com.ems.teachmate.analytics.application.port.out;

import com.ems.teachmate.analytics.domain.model.ConceptEvidence;
import com.ems.teachmate.analytics.domain.model.ConceptTwinState;
import com.ems.teachmate.analytics.domain.model.TwinScope;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public interface StudentTwinStore {
  void lock(TwinScope scope);

  boolean hasEvidence(TwinScope scope, UUID attemptId, int scoreVersion);

  Set<UUID> insertEvidence(List<ConceptEvidence> rows);

  List<ConceptEvidence> evidenceFor(TwinScope scope, Set<UUID> concepts);

  void appendState(TwinScope scope, ConceptTwinState state);

  Map<UUID, ConceptTwinState> latestStates(TwinScope scope, Set<UUID> concepts);

  List<ConceptTwinState> stateHistory(TwinScope scope);

  List<ConceptLabel> classroomConcepts(UUID workspaceId, UUID classroomId);

  record ConceptLabel(UUID id, String name, String subjectName) {}
}
