package com.ems.teachmate.moderation.application.service;

import com.ems.teachmate.moderation.domain.exception.InvalidModerationRequestException;

final class ModerationRequests {
  private ModerationRequests() {}

  static <T> T required(T value, String field) {
    if (value == null) {
      throw new InvalidModerationRequestException(field, "Trường này là bắt buộc.");
    }
    return value;
  }

  static String text(String value, String field, int max, boolean required) {
    String trimmed = value == null ? "" : value.strip();
    if ((required && trimmed.isEmpty())
        || (value != null && value.length() > max)
        || trimmed.indexOf(0) >= 0) {
      throw new InvalidModerationRequestException(
          field, "Nội dung phải hợp lệ và tối đa " + max + " ký tự.");
    }
    return trimmed.isEmpty() ? null : trimmed;
  }

  static void pageSize(int limit) {
    if (limit < 1 || limit > 100) {
      throw new InvalidModerationRequestException("/limit", "Số mục phải từ 1 đến 100.");
    }
  }
}
