package com.ems.teachmate.telemetry.domain.model;

public enum RejectionCode {
  INVALID_EVENT("Sự kiện không đúng định dạng."),
  UNSUPPORTED_EVENT_TYPE("Loại sự kiện chưa được hỗ trợ."),
  UNSUPPORTED_SCHEMA_VERSION("Phiên bản sự kiện chưa được hỗ trợ."),
  INVALID_PAYLOAD("Dữ liệu sự kiện không hợp lệ."),
  IDENTIFIER_MISMATCH("Mã bài làm hoặc câu hỏi trong dữ liệu sự kiện không khớp."),
  ATTEMPT_NOT_FOUND("Không tìm thấy bài làm hợp lệ."),
  QUESTION_NOT_IN_ATTEMPT("Câu hỏi không thuộc bài làm."),
  OCCURRED_AT_OUT_OF_RANGE("Thời điểm sự kiện nằm ngoài khoảng hợp lệ."),
  EVENT_ID_CONFLICT("Mã sự kiện đã được dùng cho một sự kiện khác."),
  ANALYTICS_NOT_PERMITTED("Chưa có quyền xử lý dữ liệu cho mục đích phân tích học tập.");

  private final String message;

  RejectionCode(String message) {
    this.message = message;
  }

  public String message() {
    return message;
  }
}
