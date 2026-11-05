package com.ems.teachmate.curriculum.domain.exception;

public class CurriculumAccessDeniedException extends RuntimeException {
  public CurriculumAccessDeniedException() {
    super("Bạn không có quyền quản lý khung chương trình trong không gian hiện tại.");
  }
}
