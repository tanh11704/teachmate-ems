package com.ems.teachmate.subscription.application.query;

import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

public record ActiveStudentPage(
    YearMonth cycle,
    ActiveStudentMeterStatus status,
    List<Item> items,
    int page,
    int size,
    long total) {
  public record Item(UUID studentId, String displayName) {}
}
