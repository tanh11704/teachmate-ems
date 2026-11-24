package com.ems.teachmate.featureflag.presentation.controller;

import com.ems.teachmate.featureflag.application.exception.InvalidFlagChangeQueryException;
import com.ems.teachmate.featureflag.application.query.FlagChangeCursor;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class FlagChangeCursorCodec {
  String encode(FlagChangeCursor cursor) {
    return cursor == null
        ? null
        : Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(
                (cursor.id() + "|" + cursor.changedAt()).getBytes(StandardCharsets.UTF_8));
  }

  FlagChangeCursor decode(String value) {
    if (value == null) return null;
    try {
      String raw = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
      if (raw.length() < 38 || raw.charAt(36) != '|') throw new IllegalArgumentException();
      return new FlagChangeCursor(
          Instant.parse(raw.substring(37)), UUID.fromString(raw.substring(0, 36)));
    } catch (IllegalArgumentException | DateTimeParseException exception) {
      throw new InvalidFlagChangeQueryException(
          "cursor", "Con trỏ phân trang không hợp lệ. Vui lòng tải lại danh sách.");
    }
  }
}
