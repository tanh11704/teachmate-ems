package com.ems.teachmate.questionbank.domain.service;

import com.ems.teachmate.questionbank.domain.model.ConceptSuggestion;
import com.ems.teachmate.questionbank.domain.model.SuggestionOrigin;
import com.ems.teachmate.questionbank.domain.model.SuggestionStatus;
import java.util.List;

public final class ConceptSuggestionPolicy {
  private ConceptSuggestionPolicy() {}

  public static boolean isHighConfidence(ConceptSuggestion suggestion, double threshold) {
    return suggestion.origin() == SuggestionOrigin.AI && suggestion.confidence() >= threshold;
  }

  public static boolean isLocked(List<ConceptSuggestion> suggestions) {
    return suggestions.stream()
        .anyMatch(suggestion -> suggestion.status() == SuggestionStatus.CONFIRMED);
  }
}
