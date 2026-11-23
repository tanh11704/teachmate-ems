package com.ems.teachmate.subscription.domain.model;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

public record SubscriptionTerm(Instant startsAt, Instant endsAt) {
  public SubscriptionTerm {
    if (startsAt == null || endsAt == null) {
      throw new IllegalArgumentException("Mốc thời gian của kỳ không hợp lệ.");
    }
    startsAt = startsAt.truncatedTo(ChronoUnit.MICROS);
    endsAt = endsAt.truncatedTo(ChronoUnit.MICROS);
    if (!endsAt.isAfter(startsAt)) {
      throw new IllegalArgumentException("Mốc thời gian của kỳ không hợp lệ.");
    }
  }

  public boolean hasEndedAt(Instant at) {
    return !endsAt.isAfter(at);
  }
}
