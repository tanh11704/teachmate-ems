package com.ems.teachmate.curriculum.domain.model;

import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;

/** Shared text normalization so every curriculum item trims and limits text the same way. */
final class CurriculumText {
  static final int NAME_MAX_LENGTH = 160;

  private CurriculumText() {}

  static String required(String value, int maxLength, CurriculumErrorCode code, String field) {
    String normalized = value == null ? "" : value.trim();
    if (normalized.isEmpty() || normalized.length() > maxLength)
      throw new InvalidCurriculumDataException(code, field);
    return normalized;
  }

  static String optional(String value, int maxLength, CurriculumErrorCode code, String field) {
    if (value == null || value.isBlank()) return null;
    String normalized = value.trim();
    if (normalized.length() > maxLength) throw new InvalidCurriculumDataException(code, field);
    return normalized;
  }

  static int sortOrder(int value) {
    if (value < 0)
      throw new InvalidCurriculumDataException(
          CurriculumErrorCode.SORT_ORDER_INVALID, "/sortOrder");
    return value;
  }
}
