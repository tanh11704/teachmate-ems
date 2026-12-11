package com.ems.teachmate.attempt.domain.model;

import java.util.List;
import java.util.UUID;

public record AttemptReview(boolean open, List<UUID> flaggedQuestionIds) {
  public AttemptReview {
    flaggedQuestionIds = List.copyOf(flaggedQuestionIds);
  }
}
