package com.ems.teachmate.classroom.application.query;

import java.util.List;

public record RosterImportPreview(
    String fileName,
    List<String> headers,
    String emailColumn,
    int totalRows,
    List<Row> rows,
    Summary summary) {
  public record Row(
      int rowNumber,
      String email,
      String maskedEmail,
      String studentDisplayName,
      String outcome,
      String reasonCode,
      String reason) {}

  public record Summary(int create, int skip, int fail) {}
}
