package com.ems.teachmate.featureflag.application.query;

import com.ems.teachmate.featureflag.application.exception.InvalidFlagChangeQueryException;
import java.time.Instant;
import java.util.UUID;

public record FlagChangeCursor(Instant changedAt, UUID id) {
  public FlagChangeCursor {
    if (changedAt == null || id == null) {
      throw new InvalidFlagChangeQueryException("cursor", "Con trỏ phân trang không hợp lệ.");
    }
  }
}
