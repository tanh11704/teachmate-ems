package com.ems.teachmate.questionbank.domain.exception;

public class QuestionImportSourceGoneException extends RuntimeException {
  public QuestionImportSourceGoneException() {
    super("Tệp nguồn và ảnh tạm đã hết thời hạn lưu trữ.");
  }
}
