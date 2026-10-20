package com.ems.teachmate.questionbank.application.query;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Stable bank-history response, separate from domain and persistence representations. */
public record QuestionRevisionView(
    UUID id,
    UUID workspaceId,
    UUID authorId,
    String content,
    String type,
    List<AnswerItemView> answerItems,
    String shortAnswer,
    Integer shortAnswerMaxLength,
    String gradingGuide,
    String subject,
    int expectedTimeSeconds,
    String cognitiveLevel,
    String lifecycle,
    String visibility,
    String source,
    String sourceDocument,
    String sourceVersion,
    String sourceExam,
    String importBatch,
    Integer sourcePage,
    int version,
    List<String> concepts,
    Instant createdAt,
    Instant updatedAt) {
  public QuestionRevisionView {
    answerItems = List.copyOf(answerItems);
    concepts = List.copyOf(concepts);
  }

  public record AnswerItemView(String itemKey, String content, boolean correct) {}
}
