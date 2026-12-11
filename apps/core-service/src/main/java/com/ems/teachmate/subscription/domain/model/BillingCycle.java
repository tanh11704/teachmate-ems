package com.ems.teachmate.subscription.domain.model;

import com.ems.teachmate.subscription.domain.exception.InvalidSubscriptionDataException;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;

public record BillingCycle(YearMonth month) {
  public BillingCycle {
    if (month == null) {
      throw new InvalidSubscriptionDataException("month", "Tháng không được để trống.");
    }
  }

  public static BillingCycle of(Instant at, ZoneId zone) {
    return new BillingCycle(YearMonth.from(at.atZone(zone)));
  }

  public BillingCycle previous() {
    return new BillingCycle(month.minusMonths(1));
  }

  public Instant startsAt(ZoneId zone) {
    return month.atDay(1).atStartOfDay(zone).toInstant();
  }

  public Instant endsAt(ZoneId zone) {
    return month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant();
  }

  public boolean isClosedAt(Instant now, ZoneId zone) {
    return !endsAt(zone).isAfter(now);
  }
}
