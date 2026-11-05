package com.ems.teachmate.identity.domain.model;

public enum OnboardingIntent {
  TEACHING,
  LEARNING,
  PARENTING;

  public WorkspaceType workspaceType() {
    return switch (this) {
      case TEACHING -> WorkspaceType.PERSONAL;
      case LEARNING, PARENTING -> WorkspaceType.ACCOUNT;
    };
  }

  public String workspaceName() {
    return switch (this) {
      case TEACHING -> "Không gian cá nhân";
      case LEARNING -> "Hồ sơ học sinh";
      case PARENTING -> "Hồ sơ phụ huynh";
    };
  }

  public String initialRoleCode() {
    return switch (this) {
      case TEACHING -> "TEACHER";
      case LEARNING -> "STUDENT";
      case PARENTING -> "PARENT";
    };
  }
}
