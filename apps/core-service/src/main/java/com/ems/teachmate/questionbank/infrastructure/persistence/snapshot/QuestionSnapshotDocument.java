package com.ems.teachmate.questionbank.infrastructure.persistence.snapshot;

import java.util.List;
import java.util.UUID;

/**
 * Frozen schema V1. Evolve through new schema versions/upcasters, never by mirroring domain edits.
 */
public record QuestionSnapshotDocument(
    int schemaVersion,
    UUID id,
    UUID workspaceId,
    UUID authorId,
    String content,
    String type,
    List<AnswerItemDocument> answerItems,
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
    String createdAt,
    String updatedAt) {
  public QuestionSnapshotDocument {
    answerItems = List.copyOf(answerItems);
    concepts = List.copyOf(concepts);
  }

  public record AnswerItemDocument(String itemKey, String content, boolean correct) {}
}
