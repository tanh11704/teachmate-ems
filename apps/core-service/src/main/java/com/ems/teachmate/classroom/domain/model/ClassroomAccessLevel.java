package com.ems.teachmate.classroom.domain.model;

public enum ClassroomAccessLevel {
  WORKSPACE_ADMIN,
  OWNER,
  CO_TEACHER,
  ASSISTANT;

  public boolean canRead() {
    return true;
  }

  public boolean canManageStudents() {
    return this != ASSISTANT;
  }

  public boolean canAdminister() {
    return this == OWNER || this == WORKSPACE_ADMIN;
  }

  public String apiRole() {
    return name();
  }
}
