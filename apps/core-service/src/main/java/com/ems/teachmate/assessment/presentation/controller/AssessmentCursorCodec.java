package com.ems.teachmate.assessment.presentation.controller;

import com.ems.teachmate.assessment.application.query.AssessmentCursor;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyError;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class AssessmentCursorCodec {
  private static final int UUID_LENGTH = 36;

  String encode(AssessmentCursor cursor) {
    if (cursor == null) return null;
    String raw = cursor.id() + cursor.title();
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(raw.getBytes(StandardCharsets.UTF_8));
  }

  AssessmentCursor decode(String value) {
    if (value == null || value.isBlank()) return null;
    try {
      String raw = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
      if (raw.length() <= UUID_LENGTH) throw new IllegalArgumentException("cursor too short");
      return new AssessmentCursor(
          raw.substring(UUID_LENGTH), UUID.fromString(raw.substring(0, UUID_LENGTH)));
    } catch (IllegalArgumentException exception) {
      throw new AssessmentPolicyException(
          AssessmentPolicyError.INVALID_ASSESSMENT_POLICY, "cursor");
    }
  }
}
