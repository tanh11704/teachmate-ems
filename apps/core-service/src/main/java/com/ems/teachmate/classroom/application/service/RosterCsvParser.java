package com.ems.teachmate.classroom.application.service;

import com.ems.teachmate.classroom.domain.exception.RosterImportRejectedException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class RosterCsvParser {
  private RosterCsvParser() {}

  public record Row(int rowNumber, List<String> cells) {}

  public record Parsed(List<String> headers, int emailIndex, List<Row> rows) {}

  public static Parsed parse(String source, String emailColumn, int maxRows) {
    String csv = source.startsWith("\uFEFF") ? source.substring(1) : source;
    if (csv.isBlank())
      throw rejected("CLASSROOM_IMPORT_EMPTY", "/file", "Tệp không có dòng dữ liệu.");
    // Count separators outside quotes on the first logical record.
    boolean quoted = false;
    int commas = 0;
    int semicolons = 0;
    for (int i = 0; i < csv.length(); i++) {
      char c = csv.charAt(i);
      if (c == '"') {
        if (quoted && i + 1 < csv.length() && csv.charAt(i + 1) == '"') i++;
        else quoted = !quoted;
      } else if (!quoted) {
        if (c == '\r' || c == '\n') break;
        if (c == ',') commas++;
        if (c == ';') semicolons++;
      }
    }
    char delimiter = semicolons > commas ? ';' : ',';
    List<List<String>> records = new ArrayList<>();
    List<String> cells = new ArrayList<>();
    StringBuilder cell = new StringBuilder();
    boolean inQuotes = false;
    boolean closed = false;
    for (int i = 0; i < csv.length(); i++) {
      char c = csv.charAt(i);
      if (inQuotes) {
        if (c == '"') {
          if (i + 1 < csv.length() && csv.charAt(i + 1) == '"') {
            cell.append('"');
            i++;
          } else {
            inQuotes = false;
            closed = true;
          }
        } else cell.append(c);
      } else if (c == delimiter || c == '\n' || c == '\r') {
        cells.add(cell.toString());
        cell.setLength(0);
        closed = false;
        if (c != delimiter) {
          records.add(List.copyOf(cells));
          cells.clear();
          if (c == '\r' && i + 1 < csv.length() && csv.charAt(i + 1) == '\n') i++;
          if (records.size() > maxRows + 1) throw tooMany();
        }
      } else if (c == '"' && cell.isEmpty() && !closed) inQuotes = true;
      else {
        if (closed || c == '"') throw malformed();
        cell.append(c);
      }
    }
    if (inQuotes) throw malformed();
    if (!cells.isEmpty() || !cell.isEmpty() || closed) {
      cells.add(cell.toString());
      records.add(List.copyOf(cells));
    }
    if (records.size() < 2)
      throw rejected("CLASSROOM_IMPORT_EMPTY", "/file", "Tệp không có dòng dữ liệu.");
    if (records.size() - 1 > maxRows) throw tooMany();
    List<String> headers = records.getFirst().stream().map(String::trim).toList();
    Set<String> seen = new HashSet<>();
    for (String header : headers)
      if (header.isBlank() || !seen.add(header.toLowerCase(Locale.ROOT)))
        throw rejected(
            "VALIDATION_ERROR", "/file", "Tiêu đề cột không được trống hoặc trùng nhau.");
    int emailIndex = -1;
    for (int i = 0; i < headers.size(); i++) {
      String header = headers.get(i);
      if (emailColumn != null
          ? header.equals(emailColumn)
          : Set.of("email", "e-mail", "mail", "địa chỉ email")
              .contains(header.toLowerCase(Locale.ROOT))) {
        emailIndex = i;
        break;
      }
    }
    if (emailIndex < 0)
      throw rejected(
          emailColumn == null ? "CLASSROOM_IMPORT_EMAIL_COLUMN_REQUIRED" : "VALIDATION_ERROR",
          "/emailColumn",
          "Vui lòng chọn cột email có trong tệp.");
    List<Row> rows = new ArrayList<>();
    for (int i = 1; i < records.size(); i++) {
      if (records.get(i).size() != headers.size())
        throw rejected(
            "VALIDATION_ERROR",
            "/file",
            "Số ô dữ liệu không khớp với tiêu đề cột ở dòng " + i + ".");
      rows.add(new Row(i, records.get(i)));
    }
    return new Parsed(headers, emailIndex, List.copyOf(rows));
  }

  private static RosterImportRejectedException tooMany() {
    return rejected("CLASSROOM_IMPORT_TOO_MANY_ROWS", "/file", "Tệp vượt quá số dòng cho phép.");
  }

  private static RosterImportRejectedException malformed() {
    return rejected("VALIDATION_ERROR", "/file", "Cấu trúc CSV không hợp lệ.");
  }

  private static RosterImportRejectedException rejected(String code, String field, String message) {
    return new RosterImportRejectedException(code, field, message);
  }
}
