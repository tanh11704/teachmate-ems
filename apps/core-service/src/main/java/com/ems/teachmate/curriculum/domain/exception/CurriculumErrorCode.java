package com.ems.teachmate.curriculum.domain.exception;

public enum CurriculumErrorCode {
  NAME_INVALID("Tên phải có từ 1 đến 160 ký tự."),
  GRADE_LEVEL_INVALID("Khối lớp phải có từ 1 đến 80 ký tự."),
  FRAMEWORK_INVALID("Bộ chương trình tối đa 120 ký tự."),
  DESCRIPTION_INVALID("Mô tả tối đa 1000 ký tự."),
  SORT_ORDER_INVALID("Thứ tự hiển thị không hợp lệ."),
  INVALID_PARENT("Vị trí trong khung chương trình không hợp lệ."),
  NAME_DUPLICATE("Tên đã tồn tại trong cùng cấp của khung chương trình."),
  ORDER_INVALID("Danh sách sắp xếp phải gồm đủ và đúng các mục cùng cấp."),
  PAGE_INVALID("Trang phải không âm và số mục mỗi trang phải từ 1 đến 100."),
  CONCEPT_SEARCH_INVALID(
      "Hãy chọn môn học và nhập từ khóa từ 1 đến 160 ký tự; số kết quả tối đa từ 1 đến 50."),
  CONCEPT_REFERENCE_LIMIT("Chỉ tra cứu tối đa 100 concept mỗi lần."),
  TAXONOMY_NOTE_INVALID("Ghi chú phát hành phải có từ 1 đến 500 ký tự."),
  TAXONOMY_EXPECTED_VERSION_INVALID("Phiên bản dự kiến phải là số nguyên không âm."),
  TAXONOMY_NO_CHANGES("Chưa có thay đổi để phát hành."),
  TAXONOMY_RELEASE_STALE("Phiên bản đã thay đổi, hãy kiểm tra lại trước khi phát hành."),
  SUBJECT_ACTIVE("Môn học đang được sử dụng, không thể khôi phục."),
  SUBJECT_ARCHIVED("Môn học đã được lưu trữ, không thể chỉnh sửa."),
  CONCEPT_ARCHIVED("Kiến thức đã được ẩn khỏi chương trình, hãy hiện lại trước khi chỉnh sửa."),
  HAS_CHILDREN("Không thể xóa vì vẫn còn bài học hoặc concept bên trong."),
  CONCEPT_IN_USE("Không thể xóa concept đang được sử dụng, ví dụ đã gắn với câu hỏi."),
  PREREQUISITE_CHAIN_INVALID(
      "Chiều truy vấn phải là UPSTREAM hoặc DOWNSTREAM, độ sâu từ 1 đến 10."),
  PREREQUISITE_REQUIRED("Vui lòng chọn kiến thức tiên quyết."),
  PREREQUISITE_SOURCE_INVALID("Nguồn kiến thức tiên quyết không hợp lệ."),
  PREREQUISITE_SELF("Kiến thức không thể là tiên quyết của chính nó."),
  PREREQUISITE_SUBJECT_ARCHIVED("Không thể nối với kiến thức thuộc môn học đã lưu trữ."),
  PREREQUISITE_CYCLE("Quan hệ tiên quyết sẽ tạo thành vòng lặp."),
  PREREQUISITE_DUPLICATE("Quan hệ tiên quyết đã tồn tại."),
  PREREQUISITE_LIMIT("Mỗi kiến thức chỉ có tối đa 20 tiên quyết trực tiếp."),
  PREREQUISITE_CONCEPT_ARCHIVED("Không thể thêm quan hệ với kiến thức đã ẩn.");

  private final String message;

  CurriculumErrorCode(String message) {
    this.message = message;
  }

  public String code() {
    return "CURRICULUM_" + name();
  }

  public String message() {
    return message;
  }
}
