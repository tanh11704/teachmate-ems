package com.ems.teachmate.platform.upload;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

@Component
public class CsvUploadValidator {
  public String validate(MultipartFile file, long maxBytes) {
    if (file == null || file.isEmpty())
      throw invalid("FILE_EMPTY", "Tệp tải lên không được để trống.");
    if (file.getSize() > maxBytes)
      throw invalid("FILE_TOO_LARGE", "Tệp CSV vượt quá dung lượng cho phép.");
    String name = file.getOriginalFilename();
    if (name == null
        || name.isBlank()
        || name.length() > 255
        || name.contains("/")
        || name.contains("\\")
        || name.chars().anyMatch(Character::isISOControl))
      throw invalid("FILE_NAME_INVALID", "Tên tệp không hợp lệ.");
    if (!name.toLowerCase(Locale.ROOT).endsWith(".csv") || name.length() == 4)
      throw invalid("FILE_TYPE_NOT_ALLOWED", "Vui lòng chọn tệp CSV.");
    if (file.getContentType() == null
        || !Set.of("text/csv", "application/csv", "application/vnd.ms-excel", "text/plain")
            .contains(file.getContentType().toLowerCase(Locale.ROOT)))
      throw invalid("FILE_CONTENT_TYPE_MISMATCH", "Định dạng nội dung tệp CSV không hợp lệ.");
    try (InputStream stream = file.getInputStream()) {
      byte[] bytes = stream.readNBytes((int) Math.min(maxBytes + 1, Integer.MAX_VALUE));
      if (bytes.length > maxBytes)
        throw invalid("FILE_TOO_LARGE", "Tệp CSV vượt quá dung lượng cho phép.");
      String text =
          StandardCharsets.UTF_8
              .newDecoder()
              .onMalformedInput(CodingErrorAction.REPORT)
              .onUnmappableCharacter(CodingErrorAction.REPORT)
              .decode(ByteBuffer.wrap(bytes))
              .toString();
      if (text.codePoints()
          .anyMatch(c -> Character.isISOControl(c) && c != '\t' && c != '\r' && c != '\n'))
        throw signature();
      return text.startsWith("\uFEFF") ? text.substring(1) : text;
    } catch (CharacterCodingException exception) {
      throw signature();
    } catch (IOException exception) {
      throw invalid("FILE_UNREADABLE", "Không thể đọc tệp tải lên.");
    }
  }

  private InvalidFileUploadException signature() {
    return invalid("FILE_SIGNATURE_INVALID", "Tệp CSV không hợp lệ hoặc không phải văn bản UTF-8.");
  }

  private InvalidFileUploadException invalid(String code, String message) {
    return new InvalidFileUploadException(code, message);
  }
}
