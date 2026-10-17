package com.ems.teachmate.curriculum.domain.model;

import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumException;
import java.text.Normalizer;
import java.util.UUID;

final class CurriculumFields {
  private CurriculumFields() {}

  static String text(String value, String field) {
    if (value == null || value.isBlank()) {
      throw new InvalidCurriculumException(field + " không được để trống.");
    }
    return Normalizer.normalize(value.strip(), Normalizer.Form.NFC);
  }

  static UUID id(UUID value, String field) {
    if (value == null) {
      throw new InvalidCurriculumException(field + " không được để trống.");
    }
    return value;
  }
}
