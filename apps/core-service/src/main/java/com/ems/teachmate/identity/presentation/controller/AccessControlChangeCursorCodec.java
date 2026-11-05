package com.ems.teachmate.identity.presentation.controller;

import com.ems.teachmate.identity.application.query.AccessControlChangeCursor;
import com.ems.teachmate.identity.domain.exception.InvalidPermissionAssignmentException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class AccessControlChangeCursorCodec {
  String encode(AccessControlChangeCursor cursor) {
    if (cursor == null) return null;
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString((cursor.id() + "|" + cursor.changedAt()).getBytes(StandardCharsets.UTF_8));
  }

  AccessControlChangeCursor decode(String value) {
    if (value == null) return null;
    try {
      String raw = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
      if (raw.length() < 38 || raw.charAt(36) != '|') throw new IllegalArgumentException();
      return new AccessControlChangeCursor(
          Instant.parse(raw.substring(37)), UUID.fromString(raw.substring(0, 36)));
    } catch (IllegalArgumentException | DateTimeParseException exception) {
      throw new InvalidPermissionAssignmentException(
          "Con trỏ phân trang không hợp lệ. Vui lòng tải lại danh sách.");
    }
  }
}
