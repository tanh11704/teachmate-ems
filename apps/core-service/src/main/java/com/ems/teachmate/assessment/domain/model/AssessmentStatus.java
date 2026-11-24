package com.ems.teachmate.assessment.domain.model;

public enum AssessmentStatus {
  DRAFT,
  PUBLISHED;

  public boolean editable() {
    return this == DRAFT || this == PUBLISHED;
  }
}
