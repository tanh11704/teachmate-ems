package com.ems.teachmate.curriculum.domain.exception;

public class CurriculumVersionConflictException extends RuntimeException {
  public CurriculumVersionConflictException() {
    super("Phiên bản khung chương trình đã tồn tại với nội dung khác.");
  }
}
