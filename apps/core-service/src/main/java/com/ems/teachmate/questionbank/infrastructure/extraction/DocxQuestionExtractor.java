package com.ems.teachmate.questionbank.infrastructure.extraction;

import com.ems.teachmate.questionbank.application.port.out.QuestionDocumentExtractor;
import com.ems.teachmate.questionbank.domain.exception.QuestionImportException;
import com.ems.teachmate.questionbank.infrastructure.extraction.docx.*;
import com.ems.teachmate.questionbank.infrastructure.extraction.docx.DocxBlockReader.Block;
import com.ems.teachmate.questionbank.infrastructure.extraction.docx.ThptQuestionSegmenter.Result;
import java.io.*;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.stereotype.Component;

@Component
public class DocxQuestionExtractor implements QuestionDocumentExtractor {
  public static final String DOCX =
      "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
  public static final String VERSION = "docx-parser-v1";

  public static void validate(byte[] bytes, String name, String type) {
    if (name == null || !name.toLowerCase(Locale.ROOT).endsWith(".docx") || !DOCX.equals(type))
      throw new QuestionImportException(
          "UNSUPPORTED_FORMAT",
          "Hiện chỉ hỗ trợ Word (.docx). Hãy mở PDF bằng Word và lưu lại dạng .docx.");
    if (bytes.length < 4 || bytes[0] != 'P' || bytes[1] != 'K' || bytes[2] != 3 || bytes[3] != 4)
      throw new QuestionImportException("FILE_INVALID", "Chữ ký DOCX không hợp lệ.");
    try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
      int entries = 0;
      long expanded = 0;
      HashSet<String> names = new HashSet<String>();
      byte[] buffer = new byte[8192];
      for (ZipEntry e = zip.getNextEntry(); e != null; e = zip.getNextEntry()) {
        if (++entries > 1000
            || !names.add(e.getName())
            || e.getName().contains("..")
            || e.getName().startsWith("/"))
          throw new QuestionImportException("ARCHIVE_UNSAFE", "Cấu trúc DOCX không an toàn.");
        for (int read; (read = zip.read(buffer)) != -1; )
          if ((expanded += read) > 20 * 1024 * 1024)
            throw new QuestionImportException(
                "ARCHIVE_UNSAFE", "DOCX vượt quá 20 MB sau giải nén.");
      }
      if (!names.contains("word/document.xml") || !names.contains("[Content_Types].xml"))
        throw new QuestionImportException("FILE_INVALID", "DOCX thiếu nội dung bắt buộc.");
    } catch (IOException e) {
      throw new QuestionImportException("FILE_INVALID", "Không thể đọc DOCX.");
    }
  }

  @Override
  public Extraction extract(byte[] bytes, String name, String type) {
    return extract(bytes, name, type, (stage, index) -> {});
  }

  @Override
  public Extraction extract(
      byte[] bytes, String name, String type, BiConsumer<String, Integer> progress) {
    validate(bytes, name, type);
    try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(bytes))) {
      DocxMediaExtractor media = new DocxMediaExtractor(doc);
      DocxBlockReader reader = new DocxBlockReader(media);
      List<Block> blocks =
          reader.read(
              doc,
              index -> {
                if (index % 25 == 0) progress.accept("READING", index);
              });
      long length = blocks.stream().mapToLong(b -> b.text().length()).sum();
      if (length > 100000)
        throw new QuestionImportException("TEXT_TOO_LONG", "DOCX vượt quá 100.000 ký tự.");
      progress.accept("SEGMENTING", blocks.size());
      Result result = new ThptQuestionSegmenter().segment(blocks);
      return new Extraction(
          VERSION,
          result.candidates(),
          reader.pageCount(),
          result.subject(),
          media.media(),
          blocks.size());
    } catch (QuestionImportException e) {
      throw e;
    } catch (IOException | RuntimeException e) {
      throw new QuestionImportException("FILE_INVALID", "Không thể đọc nội dung DOCX.");
    }
  }
}
