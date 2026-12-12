package com.ems.teachmate.consent.domain.model;

public enum ProcessingPurpose {
  CORE_ASSESSMENT,
  LEARNING_ANALYTICS,
  GUARDIAN_DISCLOSURE,
  RESEARCH,
  MODEL_TRAINING,
  OPTIONAL_TELEMETRY;

  public boolean requiresExplicitOptIn() {
    return this == RESEARCH || this == MODEL_TRAINING || this == OPTIONAL_TELEMETRY;
  }
}
