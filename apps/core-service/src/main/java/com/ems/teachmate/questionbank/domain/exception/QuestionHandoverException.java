package com.ems.teachmate.questionbank.domain.exception;

public class QuestionHandoverException extends RuntimeException {
  public enum Rejection {
    HANDOVER_TARGET_INVALID(
        "Người nhận phải có quyền soạn câu hỏi và đang hoạt động trong tổ chức."),
    HANDOVER_REASON_INVALID("Nhập lý do từ 1 đến 500 ký tự."),
    QUESTION_AUTHOR_STILL_ACTIVE("Tác giả vẫn có tư cách thành viên đang hoạt động trong tổ chức."),
    QUESTION_HANDOVER_REQUIRED("Cần chủ sở hữu hoặc quản lý tổ chức lưu trữ câu hỏi và ghi lý do.");

    private final String message;

    Rejection(String message) {
      this.message = message;
    }
  }

  private final Rejection rejection;

  public QuestionHandoverException(Rejection rejection) {
    super(rejection.message);
    this.rejection = rejection;
  }

  public Rejection rejection() {
    return rejection;
  }
}
