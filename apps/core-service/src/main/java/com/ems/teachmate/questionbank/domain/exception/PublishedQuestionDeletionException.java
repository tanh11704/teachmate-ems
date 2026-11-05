package com.ems.teachmate.questionbank.domain.exception;

public class PublishedQuestionDeletionException extends RuntimeException {
  public PublishedQuestionDeletionException() {
    super("Câu hỏi đã được phát hành. Vui lòng chuyển sang Lưu trữ thay vì xoá.");
  }
}
