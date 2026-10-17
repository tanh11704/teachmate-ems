package com.ems.teachmate.platform.upload;

import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

@Component
public class FileUploadValidator {
  private static final Map<String, String> TYPES =
      Map.of(
          "pdf", "application/pdf",
          "png", "image/png",
          "jpg", "image/jpeg",
          "jpeg", "image/jpeg");
  private final long maxBytes;

  public FileUploadValidator(
      @Value("${teachmate.api-protection.upload.max-bytes:15728640}") long maxBytes) {
    this.maxBytes = maxBytes;
  }

  public ValidatedFile validate(MultipartFile file) {
    if (file == null || file.isEmpty()) reject("FILE_EMPTY", "Tệp tải lên không được để trống.");
    if (file.getSize() > maxBytes)
      reject("FILE_TOO_LARGE", "Tệp tải lên vượt quá dung lượng cho phép.");
    String name = safeName(file.getOriginalFilename());
    String extension = extension(name);
    String expectedType = TYPES.get(extension);
    if (expectedType == null) reject("FILE_TYPE_NOT_ALLOWED", "Định dạng tệp không được hỗ trợ.");
    if (!expectedType.equalsIgnoreCase(file.getContentType()))
      reject("FILE_CONTENT_TYPE_MISMATCH", "Nội dung tệp không khớp với định dạng khai báo.");
    try {
      byte[] signature = file.getInputStream().readNBytes(8);
      if (!matches(extension, signature))
        reject("FILE_SIGNATURE_INVALID", "Chữ ký nội dung tệp không hợp lệ.");
    } catch (IOException exception) {
      throw new InvalidFileUploadException("FILE_UNREADABLE", "Không thể đọc tệp tải lên.");
    }
    return new ValidatedFile(name, expectedType, file.getSize());
  }

  public ValidatedFile validateImage(MultipartFile file) {
    ValidatedFile validated = validate(file);
    if (!validated.contentType().startsWith("image/"))
      reject("IMAGE_TYPE_NOT_ALLOWED", "Hình ảnh chỉ hỗ trợ định dạng PNG, JPG hoặc JPEG.");
    return validated;
  }

  private static String safeName(String original) {
    if (original == null || original.isBlank() || original.length() > 255)
      return reject("FILE_NAME_INVALID", "Tên tệp không hợp lệ.");
    if (original.indexOf('\0') >= 0 || original.contains("/") || original.contains("\\"))
      return reject("FILE_NAME_INVALID", "Tên tệp không hợp lệ.");
    return original;
  }

  private static String extension(String name) {
    int separator = name.lastIndexOf('.');
    if (separator <= 0 || separator == name.length() - 1)
      return reject("FILE_NAME_INVALID", "Tên tệp phải có phần mở rộng.");
    return name.substring(separator + 1).toLowerCase(Locale.ROOT);
  }

  private static boolean matches(String extension, byte[] bytes) {
    return switch (extension) {
      case "pdf" -> startsWith(bytes, new byte[] {'%', 'P', 'D', 'F', '-'});
      case "png" ->
          startsWith(bytes, new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});
      case "jpg", "jpeg" -> startsWith(bytes, new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF});
      default -> false;
    };
  }

  private static boolean startsWith(byte[] value, byte[] prefix) {
    if (value.length < prefix.length) return false;
    for (int index = 0; index < prefix.length; index++) {
      if (value[index] != prefix[index]) return false;
    }
    return true;
  }

  private static <T> T reject(String code, String message) {
    throw new InvalidFileUploadException(code, message);
  }

  public record ValidatedFile(String fileName, String contentType, long size) {}
}
