package com.ems.teachmate.subscription.domain.model;

import com.ems.teachmate.subscription.domain.exception.InvalidPlanTermsException;
import java.time.Instant;
import java.util.UUID;

public record PlanVersion(
    UUID id,
    int version,
    Instant effectiveFrom,
    PlanTerms terms,
    String changeNote,
    UUID createdBy,
    Instant createdAt) {
  public PlanVersion {
    if (id == null
        || version < 1
        || effectiveFrom == null
        || terms == null
        || createdBy == null
        || createdAt == null) {
      throw new InvalidPlanTermsException("Thông tin phiên bản gói không hợp lệ.");
    }
    if (changeNote == null || changeNote.isBlank() || changeNote.trim().length() > 500) {
      throw new InvalidPlanTermsException("Ghi chú thay đổi phải có từ 1 đến 500 ký tự.");
    }
    changeNote = changeNote.trim();
  }

  public boolean isEffectiveAt(Instant at) {
    return !effectiveFrom.isAfter(at);
  }
}
