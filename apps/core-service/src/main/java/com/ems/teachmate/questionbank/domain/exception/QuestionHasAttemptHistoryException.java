package com.ems.teachmate.questionbank.domain.exception;

public class QuestionHasAttemptHistoryException extends RuntimeException {
  public QuestionHasAttemptHistoryException() {
    super("Câu hỏi có lịch sử bài làm. Vui lòng chuyển sang Lưu trữ thay vì xoá.");
  }
}
