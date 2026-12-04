package com.ems.teachmate.questionbank.application.query;

import com.ems.teachmate.questionbank.domain.model.CandidateStatus;
import com.ems.teachmate.questionbank.domain.model.ReviewMode;
import com.ems.teachmate.questionbank.domain.model.SuggestionOrigin;
import com.ems.teachmate.questionbank.domain.model.SuggestionStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ConceptSuggestionQueueView(
    String modelVersion, double highConfidenceThreshold, List<CandidateItem> items) {
  public record CandidateItem(
      int candidateIndex,
      CandidateStatus candidateStatus,
      boolean locked,
      List<Mapping> confirmed,
      List<Mapping> open) {}

  public record Mapping(
      UUID suggestionId,
      UUID conceptId,
      QuestionConceptLabel label,
      Double confidence,
      boolean highConfidence,
      SuggestionOrigin origin,
      String modelVersion,
      SuggestionStatus status,
      boolean primary,
      UUID reviewedBy,
      Instant reviewedAt,
      ReviewMode reviewMode) {}
}
