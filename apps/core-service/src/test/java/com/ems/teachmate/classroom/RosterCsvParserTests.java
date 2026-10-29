package com.ems.teachmate.classroom;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.classroom.application.service.RosterCsvParser;
import com.ems.teachmate.classroom.application.service.RosterImportService;
import com.ems.teachmate.classroom.domain.exception.RosterImportRejectedException;
import com.ems.teachmate.classroom.domain.model.RosterImportRowReason;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RosterCsvParserTests {
  @Test
  void handlesQuotedRecordsNewlinesEscapedQuotesAndCrLf() {
    RosterCsvParser.Parsed parsed =
        RosterCsvParser.parse(
            "\uFEFFEmail,name\r\nA@example.test,\"A, B\nC\"\r\nb@example.test,\"A\"\"B\"\r\n",
            null,
            500);
    assertThat(parsed.headers()).containsExactly("Email", "name");
    assertThat(parsed.rows()).hasSize(2);
    assertThat(parsed.rows().getFirst().cells()).containsExactly("A@example.test", "A, B\nC");
    assertThat(parsed.rows().get(1).cells().get(1)).isEqualTo("A\"B");
    assertThat(parsed.rows().get(1).rowNumber()).isEqualTo(2);
  }

  @ParameterizedTest
  @ValueSource(strings = {"Email", "E-mail", "mail", "địa chỉ email"})
  void detectsHeadersAndSemicolon(String header) {
    RosterCsvParser.Parsed parsed =
        RosterCsvParser.parse("name;" + header + "\nAn;a@example.test", null, 500);
    assertThat(parsed.emailIndex()).isEqualTo(1);
  }

  @Test
  void rejectsMissingMappingEmptyMalformedAndTooManyRows() {
    assertRejected("email\na@example.test", "missing", 500, "VALIDATION_ERROR", "/emailColumn");
    assertRejected("name\nAn", null, 500, "CLASSROOM_IMPORT_EMAIL_COLUMN_REQUIRED", "/emailColumn");
    for (String csv : List.of("", "email", "email\n"))
      assertRejected(csv, null, 500, "CLASSROOM_IMPORT_EMPTY", "/file");
    assertRejected(
        "email\na@example.test\nb@example.test",
        null,
        1,
        "CLASSROOM_IMPORT_TOO_MANY_ROWS",
        "/file");
    for (String csv :
        List.of(
            "email,email\na,b",
            ",email\na,b",
            "email\n\"unterminated",
            "email\n\"a\"x",
            "email,name\na")) assertRejected(csv, null, 500, "VALIDATION_ERROR", "/file");
    assertThat(RosterCsvParser.parse("contact\na@example.test", "contact", 500).emailIndex())
        .isZero();
  }

  @ParameterizedTest
  @ValueSource(strings = {"=cmd()", "+cmd()", "-cmd()", "@cmd()", "\tcmd()", "\rcmd()"})
  void rejectsFormulaCellsWithoutStripping(String unsafe) {
    assertThat(RosterImportService.basicReason("a@example.test", List.of("a@example.test", unsafe)))
        .isEqualTo(RosterImportRowReason.CSV_UNSAFE_VALUE);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "bad-email", "a@b", "a @example.test", "a@example..test"})
  void rejectsInvalidEmail(String email) {
    assertThat(RosterImportService.basicReason(email, List.of(email)))
        .isEqualTo(RosterImportRowReason.EMAIL_INVALID);
  }

  @Test
  void normalizesEmailAndRejectsLength() {
    assertThat(RosterImportService.normalize(" A@Example.Test ")).isEqualTo("a@example.test");
    assertThat(RosterImportService.basicReason("a".repeat(255) + "@example.test", List.of("safe")))
        .isEqualTo(RosterImportRowReason.EMAIL_INVALID);
  }

  private void assertRejected(String csv, String mapping, int max, String code, String field) {
    assertThatThrownBy(() -> RosterCsvParser.parse(csv, mapping, max))
        .isInstanceOfSatisfying(
            RosterImportRejectedException.class,
            e -> {
              assertThat(e.code()).isEqualTo(code);
              assertThat(e.field()).isEqualTo(field);
            });
  }
}
