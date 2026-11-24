package com.ems.teachmate.subscription.domain.model;

public enum QuotaCode {
  ACTIVE_STUDENTS("Học sinh hoạt động trong chu kỳ"),
  CLASSROOMS("Lớp đang mở"),
  TEACHER_SEATS("Giáo viên trong không gian làm việc");

  private final String displayName;

  QuotaCode(String displayName) {
    this.displayName = displayName;
  }

  public String displayName() {
    return displayName;
  }
}
