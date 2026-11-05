package com.ems.teachmate.curriculum.domain.exception;

public class CurriculumNotFoundException extends RuntimeException {
  public CurriculumNotFoundException() {
    super("Không tìm thấy dữ liệu khung chương trình trong không gian hiện tại.");
  }
}
