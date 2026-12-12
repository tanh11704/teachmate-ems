package com.ems.teachmate.assessment.presentation.exception;

import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import java.util.Map;

public final class AssessmentPolicyMessages {
  private static final Map<String, String> INVALID_FIELDS =
      Map.ofEntries(
          Map.entry("type", "Vui lòng chọn loại đề."),
          Map.entry("repetition", "Vui lòng chọn chế độ lặp câu hỏi."),
          Map.entry("repetition.mode", "Vui lòng chọn chế độ lặp câu hỏi."),
          Map.entry(
              "repetition.unseenPercent",
              "Tỷ lệ câu chưa gặp phải từ 1 đến 99% và chỉ dùng cho chế độ kết hợp."),
          Map.entry(
              "repetition.minReuseIntervalDays",
              "Khoảng cách tối thiểu phải từ 0 đến 365 ngày; không áp dụng cho chế độ chỉ câu chưa gặp."),
          Map.entry(
              "repetition.maxExposuresPerStudent",
              "Giới hạn hiển thị phải từ 1 đến 100 lần; không áp dụng cho chế độ chỉ câu chưa gặp."),
          Map.entry("requestedCount", "Số câu yêu cầu phải lớn hơn 0."),
          Map.entry(
              "candidateQuestionIds", "Danh sách câu hỏi không được trống giá trị hoặc trùng câu."),
          Map.entry("title", "Tên đề phải có từ 1 đến 160 ký tự."),
          Map.entry("expectedVersion", "Phiên bản cấu hình không hợp lệ."),
          Map.entry(
              "durationSeconds",
              "Thời gian làm bài phải từ 0 đến 604800 giây; 0 là không giới hạn."),
          Map.entry("maxAttempts", "Số lần làm phải từ 1 đến 100."),
          Map.entry("feedbackReleaseMode", "Vui lòng chọn thời điểm công bố phản hồi."),
          Map.entry("feedbackDetailLevel", "Vui lòng chọn mức phản hồi."),
          Map.entry("opensAt", "Vui lòng nhập giờ mở đề."),
          Map.entry("closesAt", "Giờ kết thúc phải sau giờ bắt đầu."),
          Map.entry("reconnectGraceSeconds", "Thời gian kết nối lại phải từ 0 đến 604800 giây."),
          Map.entry("attemptsUsed", "Số lần đã làm không hợp lệ."),
          Map.entry("reason", "Vui lòng nhập lý do cấp thêm giờ."),
          Map.entry("extraTimeSeconds", "Số giây thêm phải trong giới hạn của đề đã phát hành."),
          Map.entry("status", "Bộ lọc trạng thái bài được giao không hợp lệ."),
          Map.entry("page", "Số trang phải từ 0 trở lên."),
          Map.entry("size", "Số bài trên mỗi trang phải từ 1 đến 100."),
          Map.entry("cursor", "Con trỏ phân trang không hợp lệ. Vui lòng tải lại danh sách."));

  private AssessmentPolicyMessages() {}

  static String invalidField(String field) {
    String key = field.startsWith("policy.") ? field.substring(7) : field;
    return INVALID_FIELDS.getOrDefault(key, "Giá trị không hợp lệ.");
  }

  static String of(AssessmentPolicyException exception) {
    return switch (exception.error()) {
      case ASSIGNMENT_CONCEPTS_NOT_ALLOWED ->
          "Chỉ bài bổ sung mới được có phạm vi concept đã xác nhận.";
      case ASSIGNMENT_TARGET_INVALID -> "Bài bổ sung chỉ được giao cho nhóm hoặc từng học sinh.";
      case ASSIGNMENT_CLASSROOM_NOT_FOUND -> "Không tìm thấy lớp học.";
      case ASSIGNMENT_GROUP_LABEL_INVALID ->
          "Tên nhóm phải có từ 1 đến 80 ký tự và chỉ áp dụng khi giao cho nhóm.";
      case ASSIGNMENT_NOT_FOUND -> "Không tìm thấy lần giao bài.";
      case INVALID_ASSIGNMENT_ACCOMMODATION -> invalidField(exception.field());
      case ASSIGNMENT_CONFLICT -> "Mã giao bài đã được dùng với dữ liệu khác.";
      case ASSIGNMENT_DUPLICATE_RECIPIENT -> "Học sinh đã nhận đề này.";
      case ASSIGNMENT_CLASSROOM_ARCHIVED -> "Lớp đã lưu trữ.";
      case ASSIGNMENT_PUBLICATION_NOT_FOUND -> "Không tìm thấy bản phát hành.";
      case ASSIGNMENT_RECIPIENT_NOT_ELIGIBLE -> "Học sinh không có enrollment hợp lệ trong lớp.";
      case ASSIGNMENT_WINDOW_INVALID ->
          "Khung giờ giao bài không hợp lệ hoặc ngoài khung phát hành.";
      case ASSIGNMENT_CONCEPTS_REQUIRED -> "Vui lòng chọn và xác nhận phạm vi concept đã dạy.";
      case ASSIGNMENT_DIAGNOSTIC_SCOPE_UNCOVERED ->
          "Đề đã chọn không có câu hỏi nào thuộc các concept đã xác nhận. Hãy chọn đề khác hoặc điều chỉnh phạm vi.";
      case ASSIGNMENT_CONCEPT_NOT_FOUND -> "Không tìm thấy concept hoặc không có quyền sử dụng.";
      case ASSIGNMENT_CLASSROOM_EMPTY -> "Lớp chưa có học sinh đang tham gia.";

      case ASSESSMENT_NOT_PUBLISHABLE -> "Đề chưa đủ điều kiện phát hành.";
      case ASSESSMENT_PUBLICATION_CONFLICT ->
          "Mã phát hành đã được dùng với dữ liệu khác. Vui lòng tải lại.";
      case ASSESSMENT_FEEDBACK_FROZEN ->
          "Đề đã có bài làm; không được công bố phản hồi sớm hơn hoặc chi tiết hơn.";
      case INVALID_ASSESSMENT_BLUEPRINT ->
          "Ma trận đề không hợp lệ (tối đa 50 ô, tổng tối đa 200 câu, điểm từ 0,01 đến 100).";
      case ASSESSMENT_BLUEPRINT_DUPLICATE_CELL -> "Khái niệm và mức độ này đã có trong ma trận.";
      case ASSESSMENT_BLUEPRINT_CONCEPT_INVALID ->
          "Không tìm thấy khái niệm hoặc bạn không có quyền dùng khái niệm này.";
      case ASSESSMENT_BLUEPRINT_VERSION_CONFLICT ->
          "Ma trận đề đã thay đổi. Vui lòng tải lại trước khi sinh đề.";
      case BLUEPRINT_GENERATION_CONFLICT -> "Mã lượt sinh đề đã được dùng với dữ liệu khác.";
      case INVALID_ASSESSMENT_ITEMS ->
          "Danh sách câu hỏi không hợp lệ (tối đa 200 câu, điểm từ 0,01 đến 100).";
      case ASSESSMENT_ITEM_DUPLICATE -> "Câu hỏi đã có trong đề.";
      case ASSESSMENT_ITEM_NOT_FOUND ->
          "Không tìm thấy câu hỏi hoặc bạn không có quyền dùng câu này.";
      case ASSESSMENT_ITEM_NOT_READY -> "Chỉ được thêm câu hỏi ở trạng thái Sẵn sàng.";
      case ASSESSMENT_ITEM_LICENSE_REQUIRED ->
          "Câu hỏi cần license hợp lệ trước khi dùng trong đề.";
      case ASSESSMENT_ITEM_VERSION_OUTDATED ->
          "Câu hỏi đã có phiên bản mới. Vui lòng thêm lại phiên bản hiện tại.";
      case ASSESSMENT_ITEMS_VERSION_CONFLICT ->
          "Danh sách câu hỏi đã thay đổi. Vui lòng tải lại đề.";
      case INVALID_ASSESSMENT_POLICY ->
          exception.field() == null
              ? "Cấu hình bài đánh giá không hợp lệ."
              : INVALID_FIELDS.getOrDefault(exception.field(), "Giá trị không hợp lệ.");
      case ASSESSMENT_ACCESS_DENIED -> "Không có quyền truy cập bài đánh giá.";
      case STUDENT_ASSIGNMENT_FILTER_INVALID -> invalidField(exception.field());
      case ASSESSMENT_NOT_FOUND -> "Không tìm thấy đề hoặc phiên bản cấu hình.";
      case ASSESSMENT_NOT_EDITABLE -> "Đề đã phát hành, không thể sửa trực tiếp.";
      case POLICY_VERSION_CONFLICT -> "Cấu hình đã thay đổi. Vui lòng tải lại đề.";
      case ASSESSMENT_WINDOW_CLOSED -> "Đề chưa mở hoặc đã đóng.";
      case ATTEMPT_LIMIT_EXCEEDED -> "Đã hết số lần làm bài.";
      case ATTEMPT_DEADLINE_PASSED -> "Đã hết thời gian làm bài.";
      case RECONNECT_EXPIRED -> "Đã hết thời gian kết nối lại.";
      case FEEDBACK_NOT_AVAILABLE -> "Chưa được phép xem đáp án hoặc phản hồi.";
    };
  }

  public static String blocker(
      com.ems.teachmate.assessment.domain.model.PublicationBlocker.Code code) {
    return switch (code) {
      case ASSESSMENT_HAS_NO_ITEMS -> "Đề chưa có câu hỏi.";
      case ITEM_NOT_FOUND -> "Không tìm thấy câu hỏi hoặc bạn không có quyền dùng câu này.";
      case ITEM_NOT_READY -> "Câu hỏi chưa ở trạng thái Sẵn sàng hoặc thiếu đáp án hợp lệ.";
      case ITEM_LICENSE_REQUIRED -> "Câu hỏi cần license còn hiệu lực.";
      case ITEM_VERSION_OUTDATED ->
          "Câu hỏi đã có phiên bản mới; hãy cập nhật trong danh sách câu.";
      case WINDOW_ALREADY_CLOSED -> "Khung giờ làm bài đã đóng; hãy sửa lịch trước khi phát hành.";
      case MOCK_FULL_FEEDBACK_BEFORE_CLOSE ->
          "Thi thử không được công bố lời giải đầy đủ trước khi đóng đề.";
      case FEEDBACK_FROZEN ->
          "Đề đã có bài làm; không được công bố phản hồi sớm hơn hoặc chi tiết hơn.";
      case BLUEPRINT_GENERATION_INCOMPLETE -> "Lượt sinh đề gần nhất chưa đủ câu.";
      case BLUEPRINT_OUTDATED -> "Ma trận đã thay đổi sau lượt sinh đề.";
      case ITEMS_CHANGED_AFTER_GENERATION -> "Danh sách câu đã chỉnh sau lượt sinh đề.";
    };
  }
}
