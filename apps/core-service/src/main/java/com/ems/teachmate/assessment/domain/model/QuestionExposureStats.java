package com.ems.teachmate.assessment.domain.model;

import java.time.Instant;
import java.util.UUID;

/** Aggregated submitted-attempt history for a canonical question, student and workspace. */
public record QuestionExposureStats(
    UUID questionId, int exposureCount, Instant lastExposedAt, ExposureOutcome lastOutcome) {
  public enum ExposureOutcome {
    CORRECT,
    INCORRECT
  }
}
