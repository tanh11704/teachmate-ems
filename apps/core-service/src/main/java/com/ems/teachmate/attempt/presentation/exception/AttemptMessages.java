package com.ems.teachmate.attempt.presentation.exception;

import com.ems.teachmate.attempt.domain.exception.AttemptError;

final class AttemptMessages {
  private AttemptMessages() {}

  static String of(AttemptError error) {
    return switch (error) {
      case ASSESSMENT_ACCESS_DENIED -> "Bạn không có quyền làm bài này.";
      case GUARDIAN_CONSENT_REQUIRED ->
          "Bài làm đã lưu được giữ nguyên. Cần người giám hộ xác nhận để tiếp tục; liên hệ giáo viên nếu cần hỗ trợ.";
      case ASSIGNMENT_NOT_FOUND -> "Không tìm thấy lần giao bài.";
      case ATTEMPT_NOT_FOUND -> "Không tìm thấy bài làm.";
      case ATTEMPT_WINDOW_CLOSED -> "Bài chưa mở hoặc đã đóng.";
      case ATTEMPT_LIMIT_EXCEEDED -> "Bạn đã dùng hết số lượt làm bài.";
      case ATTEMPT_CONFLICT -> "Bài làm đang được tạo, vui lòng thử lại.";
      case ATTEMPT_SNAPSHOT_UNAVAILABLE -> "Không thể tải đề của bài làm. Vui lòng thử lại.";
      case ATTEMPT_ITEM_NOT_FOUND -> "Câu hỏi không thuộc bài làm này.";
      case ATTEMPT_NOT_IN_PROGRESS -> "Bài làm đã hết giờ hoặc không còn nhận câu trả lời.";
      case ATTEMPT_DEADLINE_PASSED -> "Đã hết thời gian nộp bài.";
      case ATTEMPT_NOT_SUBMITTED -> "Bài làm chưa được nộp.";
      case FEEDBACK_RELEASE_NOT_MANUAL -> "Đề này không dùng chế độ công bố thủ công.";
      case SUBMISSION_ANSWERS_CHANGED ->
          "Câu trả lời đã thay đổi. Hãy tải lại bài làm và kiểm tra trước khi nộp.";
      case SUBMISSION_INVALID -> "Vui lòng cung cấp phiên bản các câu trả lời đã lưu.";
      case SUBMISSION_KEY_INVALID -> "Vui lòng cung cấp Idempotency-Key theo định dạng UUID.";
      case ANSWER_VERSION_CONFLICT -> "Câu trả lời đã thay đổi. Vui lòng kiểm tra bản mới nhất.";
      case ANSWER_INVALID -> "Câu trả lời không hợp lệ với loại câu hỏi.";
      case QUESTION_FEEDBACK_INVALID -> "Vui lòng kiểm tra thông tin phản hồi.";
      case QUESTION_FEEDBACK_NOT_FOUND -> "Không tìm thấy phản hồi câu hỏi.";
      case QUESTION_FEEDBACK_ALREADY_SUBMITTED -> "Em đã gửi phản hồi cho câu này.";
      case QUESTION_FEEDBACK_CLOSED -> "Phản hồi này đã được xử lý.";
      case REGRADE_INVALID -> "Vui lòng nhập lý do chấm lại từ 1 đến 500 ký tự.";
      case REGRADE_QUESTION_NOT_FOUND -> "Không tìm thấy câu hỏi hoặc phiên bản đáp án.";
      case REGRADE_VERSION_INVALID -> "Phiên bản đáp án mới không hợp lệ.";
      case REGRADE_KEY_INCOMPATIBLE ->
          "Đáp án mới không cùng loại hoặc cùng các phương án với câu đã phát hành.";
      case REGRADE_TYPE_UNSUPPORTED -> "Loại câu hỏi này chưa hỗ trợ chấm lại tự động.";
      case REVIEW_INVALID -> "Vui lòng cung cấp trạng thái bật hoặc tắt.";
      case ANSWER_TYPE_UNSUPPORTED -> "Loại câu hỏi này chưa hỗ trợ trả lời trực tuyến.";
    };
  }
}
