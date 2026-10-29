package com.ems.teachmate.guardian.domain.exception;

public class GuardianStudentNotFoundException extends GuardianException {
  public GuardianStudentNotFoundException() {
    super("Không tìm thấy học sinh đang học trong lớp.");
  }
}
