package com.ems.teachmate.analytics.presentation.exception;

import com.ems.teachmate.analytics.domain.exception.StudentTwinError;

final class StudentTwinMessages {
  private StudentTwinMessages() {}

  static String of(StudentTwinError error) {
    return switch (error) {
      case STUDENT_TWIN_NOT_FOUND -> "Không tìm thấy hồ sơ tiến triển của học sinh trong lớp này.";
      case STUDENT_TWIN_ACCESS_DENIED ->
          "Bạn không có quyền xem hồ sơ tiến triển của học sinh này.";
    };
  }
}
