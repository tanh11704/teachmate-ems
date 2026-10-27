package com.ems.teachmate.classroom.domain.exception;

public class InvalidAcademicYearException extends RuntimeException {
  public InvalidAcademicYearException() {
    super("Năm học phải có dạng YYYY-YYYY gồm hai năm liên tiếp.");
  }
}
