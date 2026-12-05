package com.ems.teachmate.moderation.presentation.controller;

import com.ems.teachmate.moderation.application.query.ModerationViews.Cursor;
import com.ems.teachmate.moderation.domain.exception.InvalidModerationRequestException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class ModerationCursorCodec {
  private static final Instant FIRST = Instant.parse("0001-01-01T00:00:00Z");
  private static final Instant LAST = Instant.parse("9999-12-31T23:59:59.999999Z");

  String encode(Cursor cursor) {
    return cursor == null
        ? null
        : Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString((cursor.id() + "|" + cursor.time()).getBytes(StandardCharsets.UTF_8));
  }

  Cursor decode(String value) {
    if (value == null) {
      return null;
    }
    try {
      if (value.length() > 100) {
        throw invalid();
      }
      String raw = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
      if (raw.length() < 38 || raw.charAt(36) != '|') {
        throw invalid();
      }
      UUID id = UUID.fromString(raw.substring(0, 36));
      Instant time = Instant.parse(raw.substring(37));
      if (time.isBefore(FIRST) || time.isAfter(LAST)) {
        throw invalid();
      }
      return new Cursor(time, id);
    } catch (IllegalArgumentException | DateTimeParseException exception) {
      throw invalid();
    }
  }

  private static InvalidModerationRequestException invalid() {
    return new InvalidModerationRequestException("/cursor", "Con trỏ phân trang không hợp lệ.");
  }
}
