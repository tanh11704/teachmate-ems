package com.ems.teachmate.assessment.domain.model;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public record RepetitionSelection(
    int requestedCount,
    List<SelectedQuestion> selected,
    Map<ExclusionReason, Integer> excluded,
    int shortfall,
    int targetUnseenCount,
    boolean ratioAdjusted) {
  public RepetitionSelection {
    selected = List.copyOf(selected);
    excluded = Map.copyOf(excluded);
  }

  public record SelectedQuestion(UUID questionId, SelectionReason reason) {}

  public enum SelectionReason {
    UNSEEN,
    PREVIOUSLY_INCORRECT,
    REPEAT_ALLOWED
  }

  public enum ExclusionReason {
    ALREADY_SEEN,
    NOT_PREVIOUSLY_INCORRECT,
    WITHIN_REUSE_INTERVAL,
    EXPOSURE_LIMIT_REACHED
  }

  public boolean satisfied() {
    return shortfall == 0;
  }
}
