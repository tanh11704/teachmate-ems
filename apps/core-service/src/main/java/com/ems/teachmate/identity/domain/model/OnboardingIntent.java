package com.ems.teachmate.identity.domain.model;

public enum OnboardingIntent {
  TEACHING,
  LEARNING,
  PARENTING;

  public Role initialRole() {
    return switch (this) {
      case TEACHING -> Role.TEACHER;
      case LEARNING -> Role.STUDENT;
      case PARENTING -> Role.PARENT;
    };
  }
}
