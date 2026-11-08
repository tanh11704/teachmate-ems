package com.ems.teachmate.questionbank.infrastructure.extraction.docx;

import java.util.*;

public final class ConfidenceScorer {
  private ConfidenceScorer() {}

  public static Map<String, Double> scores(
      boolean content,
      boolean section,
      boolean knownType,
      boolean options,
      boolean media,
      double answer) {
    return Map.of(
        "content",
        content ? 0.95 : 0.7,
        "type",
        section ? 0.95 : knownType ? 0.8 : 0.0,
        "options",
        options ? 0.95 : 0.5,
        "mediaFormula",
        media ? 0.95 : 0.3,
        "answer",
        answer,
        "taxonomy",
        0.5);
  }

  public static List<String> unresolved(Map<String, Double> scores) {
    return scores.entrySet().stream()
        .filter(
            e ->
                com.ems.teachmate.questionbank.domain.model.ExtractedQuestion.FIELDS.contains(
                        e.getKey())
                    && e.getValue() < 0.9)
        .map(Map.Entry::getKey)
        .sorted()
        .toList();
  }
}
