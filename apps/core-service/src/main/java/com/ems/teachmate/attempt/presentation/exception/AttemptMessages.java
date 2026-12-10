package com.ems.teachmate.attempt.presentation.exception;

import com.ems.teachmate.attempt.domain.exception.AttemptError;

final class AttemptMessages {
  private AttemptMessages() {}

  static String of(AttemptError error) {
    return switch (error) {
      case ASSESSMENT_ACCESS_DENIED -> "Bạn không có quyền làm bài này.";
      case ASSIGNMENT_NOT_FOUND -> "Không tìm thấy lần giao bài.";
      case ATTEMPT_NOT_FOUND -> "Không tìm thấy bài làm.";
      case ATTEMPT_WINDOW_CLOSED -> "Bài chưa mở hoặc đã đóng.";
      case ATTEMPT_LIMIT_EXCEEDED -> "Bạn đã dùng hết số lượt làm bài.";
      case ATTEMPT_CONFLICT -> "Bài làm đang được tạo, vui lòng thử lại.";
      case ATTEMPT_SNAPSHOT_UNAVAILABLE -> "Không thể tải đề của bài làm. Vui lòng thử lại.";
    };
  }
}
