package com.ems.teachmate.subscription.presentation.controller;

import com.ems.teachmate.subscription.application.exception.InvalidPlanChangeQueryException;
import com.ems.teachmate.subscription.application.query.PlanChangeCursor;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class PlanChangeCursorCodec {
  String encode(PlanChangeCursor cursor) {
    return cursor == null
        ? null
        : Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(
                (cursor.id() + "|" + cursor.changedAt()).getBytes(StandardCharsets.UTF_8));
  }

  PlanChangeCursor decode(String value) {
    if (value == null) return null;
    try {
      String raw = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
      if (raw.length() < 38 || raw.charAt(36) != '|') throw new IllegalArgumentException();
      return new PlanChangeCursor(
          Instant.parse(raw.substring(37)), UUID.fromString(raw.substring(0, 36)));
    } catch (IllegalArgumentException | DateTimeParseException exception) {
      throw new InvalidPlanChangeQueryException(
          "cursor", "Con trỏ phân trang không hợp lệ. Vui lòng tải lại danh sách.");
    }
  }
}
