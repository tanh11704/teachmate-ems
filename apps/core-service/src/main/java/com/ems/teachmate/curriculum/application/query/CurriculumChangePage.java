package com.ems.teachmate.curriculum.application.query;

import com.ems.teachmate.curriculum.domain.model.CurriculumChange;
import java.util.List;

public record CurriculumChangePage(
    List<CurriculumChange> items,
    int page,
    int size,
    long totalItems,
    int totalPages,
    boolean hasNext) {
  public CurriculumChangePage {
    items = List.copyOf(items);
  }
}
