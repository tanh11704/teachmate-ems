package com.ems.teachmate.curriculum.domain.exception;

public class CurriculumAccessDeniedException extends RuntimeException {
  public CurriculumAccessDeniedException() {
    super("Khung chương trình hoặc nguồn tham chiếu nằm ngoài phạm vi được phép truy cập.");
  }
}
