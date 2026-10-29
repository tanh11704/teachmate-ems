package com.ems.teachmate.assessment.application.query;

import com.ems.teachmate.assessment.domain.model.AssessmentItem;
import java.math.BigDecimal;
import java.util.*;

public record CompositionView(
    UUID assessmentId,
    int itemsVersion,
    int itemCount,
    BigDecimal totalPoints,
    int totalExpectedTimeSeconds,
    List<ItemView> items) {
  public record ItemView(int position, AssessmentItem item, CatalogQuestion question) {}
}
