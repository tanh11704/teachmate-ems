package com.ems.teachmate.assessment.domain.model;

import com.ems.teachmate.assessment.domain.exception.*;
import java.util.UUID;

public record BlueprintCell(UUID conceptId, BlueprintLevel level, int questionCount) {
  public BlueprintCell {
    if (conceptId == null || level == null || questionCount < 1 || questionCount > 200)
      throw new AssessmentPolicyException(
          AssessmentPolicyError.INVALID_ASSESSMENT_BLUEPRINT,
          conceptId == null ? "conceptId" : level == null ? "cognitiveLevel" : "questionCount");
  }
}
