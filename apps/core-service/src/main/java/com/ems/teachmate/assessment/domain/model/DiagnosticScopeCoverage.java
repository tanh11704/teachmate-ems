package com.ems.teachmate.assessment.domain.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public record DiagnosticScopeCoverage(
    Map<UUID, Integer> questionCountByConcept,
    List<UUID> uncoveredConceptIds,
    int questionCount,
    int outOfScopeQuestionCount) {
  public DiagnosticScopeCoverage {
    questionCountByConcept =
        Collections.unmodifiableMap(new LinkedHashMap<>(questionCountByConcept));
    uncoveredConceptIds = List.copyOf(uncoveredConceptIds);
  }

  public static DiagnosticScopeCoverage of(
      List<UUID> confirmedConceptIds, Map<UUID, Set<UUID>> conceptsByQuestion) {
    Map<UUID, Integer> counts = new LinkedHashMap<>();
    confirmedConceptIds.forEach(id -> counts.put(id, 0));
    int outOfScope = 0;
    for (Set<UUID> questionConcepts : conceptsByQuestion.values()) {
      boolean covered = false;
      for (UUID id : questionConcepts) {
        if (counts.computeIfPresent(id, (key, count) -> count + 1) != null) covered = true;
      }
      if (!covered) outOfScope++;
    }
    List<UUID> uncovered = confirmedConceptIds.stream().filter(id -> counts.get(id) == 0).toList();
    return new DiagnosticScopeCoverage(counts, uncovered, conceptsByQuestion.size(), outOfScope);
  }

  public boolean empty() {
    return questionCount == outOfScopeQuestionCount;
  }
}
