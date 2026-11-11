package com.ems.teachmate.questionbank.infrastructure.persistence.snapshot;

import java.util.List;
import java.util.UUID;

/** Storage schema V2 captures curriculum labels independently of the current curriculum. */
public record QuestionSnapshotDocumentV2(
    int schemaVersion,
    UUID id,
    UUID workspaceId,
    UUID authorId,
    String content,
    String type,
    List<QuestionSnapshotDocument.AnswerItemDocument> answerItems,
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
    List<ConceptMappingDocument> conceptMappings,
    String createdAt,
    String updatedAt) {
  public QuestionSnapshotDocumentV2 {
    answerItems = List.copyOf(answerItems);
    concepts = List.copyOf(concepts);
    conceptMappings = List.copyOf(conceptMappings);
  }

  public record ConceptMappingDocument(
      UUID conceptId,
      boolean primary,
      String name,
      String subjectName,
      String chapterName,
      String lessonName,
      String source) {}
}
