package com.ems.teachmate.classroom.domain.model;

import com.ems.teachmate.classroom.domain.exception.*;
import java.text.Normalizer;
import java.time.Instant;
import java.util.UUID;

public record StudentGroup(
    UUID id, UUID classroomId, String name, Instant createdAt, Instant updatedAt) {
  public static String normalizeName(String raw) {
    if (raw == null) throw new StudentGroupRejectedException(StudentGroupRejection.NAME_INVALID);
    String name = Normalizer.normalize(raw.trim(), Normalizer.Form.NFC);
    if (name.isBlank()
        || name.codePointCount(0, name.length()) > 100
        || name.codePoints().anyMatch(Character::isISOControl))
      throw new StudentGroupRejectedException(StudentGroupRejection.NAME_INVALID);
    return name;
  }
}
