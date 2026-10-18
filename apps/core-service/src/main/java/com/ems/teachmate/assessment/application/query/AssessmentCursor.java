package com.ems.teachmate.assessment.application.query;

import com.ems.teachmate.assessment.domain.model.Assessment;
import java.util.UUID;

public record AssessmentCursor(String title, UUID id) {
  public static AssessmentCursor after(Assessment assessment) {
    return new AssessmentCursor(assessment.title(), assessment.id());
  }
}
