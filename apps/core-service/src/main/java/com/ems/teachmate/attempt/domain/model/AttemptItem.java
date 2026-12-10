package com.ems.teachmate.attempt.domain.model;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record AttemptItem(
    int position,
    UUID questionId,
    int questionVersion,
    BigDecimal points,
    List<String> answerOrder) {
  public AttemptItem {
    if (position < 1
        || position > 200
        || questionId == null
        || questionVersion < 1
        || points == null
        || points.signum() <= 0
        || points.compareTo(BigDecimal.valueOf(100)) > 0
        || points.scale() > 2) {
      throw new IllegalArgumentException("Invalid attempt item");
    }
    answerOrder = List.copyOf(answerOrder);
  }
}
