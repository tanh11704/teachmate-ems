package com.ems.teachmate.questionbank.infrastructure.extraction.docx;

import com.ems.teachmate.questionbank.application.port.out.QuestionDocumentExtractor.Media;
import com.ems.teachmate.questionbank.domain.exception.QuestionImportException;
import java.security.*;
import java.util.*;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFPictureData;

public final class DocxMediaExtractor {
  private final XWPFDocument document;
  private final Map<String, Media> media = new LinkedHashMap<>();
  private final Set<String> visited = new HashSet<>();
  private final Map<String, String> references = new HashMap<>();

  public DocxMediaExtractor(XWPFDocument document) {
    this.document = document;
  }

  public String image(String ref) {
    if (references.containsKey(ref)) return references.get(ref);
    visited.add(ref);
    if (visited.size() > 50)
      throw new QuestionImportException("TOO_MANY_IMAGES", "Tối đa 50 ảnh mỗi tệp.");
    XWPFPictureData picture = document.getPictureDataByID(ref);
    if (picture == null) return "[Hình không hỗ trợ]";
    byte[] bytes = picture.getData();
    String type = type(bytes);
    if (type == null || bytes.length > 5 * 1024 * 1024) return "[Hình không hỗ trợ]";
    if (references.size() >= 50)
      throw new QuestionImportException("TOO_MANY_IMAGES", "Tối đa 50 ảnh mỗi tệp.");
    String hash = hash(bytes);
    media.putIfAbsent(hash, new Media(bytes, type, type.equals("image/png") ? "png" : "jpg"));
    String text = "![Hình " + (references.size() + 1) + "](import-media://" + hash + ")";
    references.put(ref, text);
    return text;
  }

  public Map<String, Media> media() {
    return Map.copyOf(media);
  }

  public static String type(byte[] b) {
    if (b.length >= 8
        && Arrays.equals(Arrays.copyOf(b, 8), new byte[] {(byte) 137, 80, 78, 71, 13, 10, 26, 10}))
      return "image/png";
    if (b.length >= 3 && (b[0] & 255) == 255 && (b[1] & 255) == 216 && (b[2] & 255) == 255)
      return "image/jpeg";
    return null;
  }

  public static String hash(byte[] b) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
