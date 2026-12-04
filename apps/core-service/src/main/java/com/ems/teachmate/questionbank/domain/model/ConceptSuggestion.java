package com.ems.teachmate.questionbank.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record ConceptSuggestion(
    UUID id,
    UUID workspaceId,
    UUID importId,
    int candidateIndex,
    UUID conceptId,
    UUID subjectId,
    SuggestionOrigin origin,
    Double confidence,
    String modelVersion,
    SuggestionStatus status,
    boolean primary,
    UUID reviewedBy,
    Instant reviewedAt,
    ReviewMode reviewMode,
    Instant createdAt) {

  public ConceptSuggestion {
    Objects.requireNonNull(id);
    Objects.requireNonNull(workspaceId);
    Objects.requireNonNull(importId);
    Objects.requireNonNull(conceptId);
    Objects.requireNonNull(origin);
    Objects.requireNonNull(status);
    Objects.requireNonNull(createdAt);
    if (candidateIndex < 0
        || (confidence != null && !(confidence >= 0 && confidence <= 1))
        || (modelVersion != null && modelVersion.length() > 120)
        || (origin == SuggestionOrigin.AI
            && (confidence == null || modelVersion == null || modelVersion.isBlank()))) {
      throw new IllegalArgumentException("Nguồn gợi ý khái niệm không hợp lệ.");
    }
    boolean reviewed = status == SuggestionStatus.CONFIRMED || status == SuggestionStatus.REJECTED;
    if (reviewed != (reviewedBy != null)
        || reviewed != (reviewedAt != null)
        || reviewed != (reviewMode != null)
        || (primary && status != SuggestionStatus.CONFIRMED)) {
      throw new IllegalArgumentException("Trạng thái duyệt gợi ý khái niệm không hợp lệ.");
    }
  }

  public ConceptSuggestion confirmed(UUID by, Instant at, ReviewMode mode, boolean primary) {
    if (status != SuggestionStatus.SUGGESTED) {
      throw new IllegalArgumentException("Chỉ có thể xác nhận gợi ý đang mở.");
    }
    return decision(SuggestionStatus.CONFIRMED, primary, by, at, mode);
  }

  public ConceptSuggestion rejected(UUID by, Instant at) {
    if (status != SuggestionStatus.SUGGESTED) {
      throw new IllegalArgumentException("Chỉ có thể từ chối gợi ý đang mở.");
    }
    return decision(SuggestionStatus.REJECTED, false, by, at, ReviewMode.SINGLE);
  }

  public ConceptSuggestion superseded() {
    if (status != SuggestionStatus.SUGGESTED && status != SuggestionStatus.CONFIRMED) {
      throw new IllegalArgumentException("Gợi ý này đã bị thay thế hoặc từ chối.");
    }
    return decision(SuggestionStatus.SUPERSEDED, false, null, null, null);
  }

  public ConceptSuggestion withPrimary(boolean primary) {
    return decision(status, primary, reviewedBy, reviewedAt, reviewMode);
  }

  private ConceptSuggestion decision(
      SuggestionStatus status, boolean primary, UUID by, Instant at, ReviewMode mode) {
    return new ConceptSuggestion(
        id,
        workspaceId,
        importId,
        candidateIndex,
        conceptId,
        subjectId,
        origin,
        confidence,
        modelVersion,
        status,
        primary,
        by,
        at,
        mode,
        createdAt);
  }
}
