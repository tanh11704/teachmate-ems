package com.ems.teachmate.questionbank.domain.exception;

public class QuestionNotReadyException extends RuntimeException {
  public QuestionNotReadyException() {
    super(
        "Chỉ câu hỏi riêng Sẵn sàng hoặc câu hỏi dùng chung Đã duyệt có đáp án hợp lệ mới được phát hành.");
  }
}
