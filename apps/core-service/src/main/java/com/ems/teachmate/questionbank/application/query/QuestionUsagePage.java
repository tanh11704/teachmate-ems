package com.ems.teachmate.questionbank.application.query;

import java.util.List;

public record QuestionUsagePage(
    List<QuestionUsageView> items, int page, int size, long totalItems, boolean hasNext) {
  public QuestionUsagePage {
    items = List.copyOf(items);
  }
}
