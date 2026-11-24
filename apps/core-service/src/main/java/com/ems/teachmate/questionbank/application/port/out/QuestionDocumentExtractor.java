package com.ems.teachmate.questionbank.application.port.out;

import com.ems.teachmate.questionbank.domain.model.ExtractedQuestion;
import java.util.*;
import java.util.function.BiConsumer;

public interface QuestionDocumentExtractor {
  Extraction extract(byte[] document, String fileName, String contentType);

  default Extraction extract(
      byte[] document, String name, String type, BiConsumer<String, Integer> progress) {
    return extract(document, name, type);
  }

  record Media(byte[] bytes, String contentType, String extension) {}

  record Extraction(
      String version,
      List<ExtractedQuestion> candidates,
      Integer pageCount,
      String subject,
      Map<String, Media> media,
      int blockCount) {
    public Extraction(String version, List<ExtractedQuestion> candidates) {
      this(version, candidates, null, null, Map.of(), 0);
    }
  }
}
