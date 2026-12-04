package com.ems.teachmate.audit.presentation.controller;

import com.ems.teachmate.audit.application.exception.InvalidAuditQueryException;
import com.ems.teachmate.audit.application.query.AuditTimelineCursor;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class AuditTimelineCursorCodec {
  String encode(AuditTimelineCursor cursor) {
    if (cursor == null) return null;
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString((cursor.id() + "|" + cursor.occurredAt()).getBytes(StandardCharsets.UTF_8));
  }

  AuditTimelineCursor decode(String value) {
    if (value == null) return null;
    try {
      String raw = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
      if (raw.length() < 38 || raw.charAt(36) != '|') throw new IllegalArgumentException();
      return new AuditTimelineCursor(
          Instant.parse(raw.substring(37)), UUID.fromString(raw.substring(0, 36)));
    } catch (IllegalArgumentException | DateTimeParseException exception) {
      throw new InvalidAuditQueryException("cursor");
    }
  }
}
