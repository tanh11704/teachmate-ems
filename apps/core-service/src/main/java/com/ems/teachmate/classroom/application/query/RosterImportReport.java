package com.ems.teachmate.classroom.application.query;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record RosterImportReport(int created, int skipped, int failed, List<Row> rows) {
  public record Row(
      int rowNumber,
      String maskedEmail,
      String outcome,
      String reasonCode,
      String reason,
      UUID invitationId,
      Instant expiresAt) {}
}
