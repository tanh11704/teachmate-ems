package com.ems.teachmate.identity.domain.model;

public enum OnboardingIntent {
  TEACHING,
  LEARNING,
  PARENTING;

  public String initialRoleCode() {
    return switch (this) {
      case TEACHING -> "TEACHER";
      case LEARNING -> "STUDENT";
      case PARENTING -> "PARENT";
    };
  }
}
