package com.ems.teachmate.platform.upload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.platform.upload.FileUploadValidator.ValidatedFile;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

class FileUploadValidatorTests {
  private final FileUploadValidator validator = new FileUploadValidator(1024);

  @Test
  void acceptsPdfOnlyWhenExtensionMimeAndSignatureAgree() {
    MockMultipartFile file =
        new MockMultipartFile(
            "file", "de-thi.pdf", "application/pdf", "%PDF-1.7 content".getBytes());

    ValidatedFile result = validator.validate(file);

    assertThat(result.fileName()).isEqualTo("de-thi.pdf");
    assertThat(result.contentType()).isEqualTo("application/pdf");
  }

  @Test
  void rejectsPathTraversalAndSpoofedContent() {
    MockMultipartFile traversal =
        new MockMultipartFile("file", "../de-thi.pdf", "application/pdf", "%PDF-1.7".getBytes());
    MockMultipartFile spoofed =
        new MockMultipartFile("file", "de-thi.pdf", "application/pdf", "not-a-pdf".getBytes());

    assertThatThrownBy(() -> validator.validate(traversal))
        .isInstanceOf(InvalidFileUploadException.class)
        .hasMessage("Tên tệp không hợp lệ.");
    assertThatThrownBy(() -> validator.validate(spoofed))
        .isInstanceOf(InvalidFileUploadException.class)
        .hasMessage("Chữ ký nội dung tệp không hợp lệ.");
  }
}
