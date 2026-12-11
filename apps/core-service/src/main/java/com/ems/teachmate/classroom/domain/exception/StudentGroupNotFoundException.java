package com.ems.teachmate.classroom.domain.exception;

public class StudentGroupNotFoundException extends RuntimeException {
  public StudentGroupNotFoundException() {
    super("Không tìm thấy nhóm học sinh.");
  }
}
