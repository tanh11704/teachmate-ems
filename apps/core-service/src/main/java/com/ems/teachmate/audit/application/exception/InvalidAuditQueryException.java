package com.ems.teachmate.audit.application.exception;

public class InvalidAuditQueryException extends RuntimeException {
  private final String field;

  public InvalidAuditQueryException(String field) {
    super(
        switch (field) {
          case "filter" -> "Hãy nhập mã truy vết, mã đối tượng hoặc tenant để tra cứu.";
          case "correlationId" -> "Mã truy vết không hợp lệ.";
          case "targetId" -> "Mã đối tượng tối đa 64 ký tự và không chứa khoảng trắng.";
          case "from" -> "Thời điểm bắt đầu phải trước thời điểm kết thúc.";
          case "to" -> "Khoảng thời gian tra cứu tối đa 90 ngày.";
          case "limit" -> "Số lượng bản ghi phải từ 1 đến 100.";
          case "cursor" -> "Con trỏ phân trang không hợp lệ. Vui lòng tải lại danh sách.";
          case null, default -> "Truy vấn truy vết không hợp lệ.";
        });
    this.field = field;
  }

  public String field() {
    return field;
  }
}
