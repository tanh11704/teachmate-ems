package com.ems.teachmate.curriculum.application.query;

import java.util.List;

public record CurriculumChangePageView(
    List<CurriculumChangeView> items,
    int page,
    int size,
    long totalItems,
    int totalPages,
    boolean hasNext) {
  public CurriculumChangePageView {
    items = List.copyOf(items);
  }
}
