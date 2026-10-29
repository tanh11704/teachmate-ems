package com.ems.teachmate.platform;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.platform.upload.CsvUploadValidator;
import com.ems.teachmate.platform.upload.InvalidFileUploadException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

class CsvUploadValidatorTests {
  private final CsvUploadValidator validator = new CsvUploadValidator();

  @Test
  void rejectsExtensionMimeEncodingNulUnsafeNameAndSize() {
    reject("roster.txt", "text/csv", new byte[] {65}, 100, "FILE_TYPE_NOT_ALLOWED");
    reject("roster.csv", "image/png", new byte[] {65}, 100, "FILE_CONTENT_TYPE_MISMATCH");
    reject("roster.csv", "text/csv", new byte[] {(byte) 0xc3, 0x28}, 100, "FILE_SIGNATURE_INVALID");
    reject("roster.csv", "text/csv", new byte[] {65, 0}, 100, "FILE_SIGNATURE_INVALID");
    reject("roster.csv", "text/csv", new byte[] {65, 66}, 1, "FILE_TOO_LARGE");
    reject("../roster.csv", "text/csv", new byte[] {65}, 100, "FILE_NAME_INVALID");
    reject("roster\n.csv", "text/csv", new byte[] {65}, 100, "FILE_NAME_INVALID");
    reject("roster.csv", "text/csv", new byte[] {}, 100, "FILE_EMPTY");
  }

  @Test
  void acceptsUtf8BomAndSupportedBrowserTypes() {
    for (String mime :
        java.util.List.of("text/csv", "application/csv", "application/vnd.ms-excel", "text/plain"))
      assertThat(
              validator.validate(
                  new MockMultipartFile(
                      "file",
                      "roster.CSV",
                      mime,
                      "\uFEFFemail\r\na@example.test".getBytes(StandardCharsets.UTF_8)),
                  100))
          .isEqualTo("email\r\na@example.test");
  }

  private void reject(String name, String type, byte[] bytes, long max, String code) {
    assertThatThrownBy(
            () -> validator.validate(new MockMultipartFile("file", name, type, bytes), max))
        .isInstanceOfSatisfying(
            InvalidFileUploadException.class, e -> assertThat(e.code()).isEqualTo(code));
  }
}
