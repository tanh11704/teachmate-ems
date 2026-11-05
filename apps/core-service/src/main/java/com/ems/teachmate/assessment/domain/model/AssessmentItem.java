package com.ems.teachmate.assessment.domain.model;

import com.ems.teachmate.assessment.domain.exception.*;
import java.math.BigDecimal;
import java.util.UUID;

public record AssessmentItem(UUID questionId, int questionVersion, BigDecimal points) {
  public AssessmentItem {
    if (questionId == null
        || questionVersion < 1
        || points == null
        || points.signum() <= 0
        || points.compareTo(new BigDecimal("100")) > 0
        || points.scale() > 2)
      throw new AssessmentPolicyException(AssessmentPolicyError.INVALID_ASSESSMENT_ITEMS, null);
    points = points.setScale(2);
  }
}
