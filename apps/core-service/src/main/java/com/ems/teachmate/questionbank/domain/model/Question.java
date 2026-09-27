package com.ems.teachmate.questionbank.domain.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record Question(
    UUID id,
    UUID workspaceId,
    UUID authorId,
    String content,
    QuestionType type,
    List<AnswerItem> answerItems,
    String shortAnswer,
    Integer shortAnswerMaxLength,
    String gradingGuide,
    int expectedTimeSeconds,
    CognitiveLevel cognitiveLevel,
    String source,
    List<String> concepts,
    Instant createdAt,
    Instant updatedAt) {
  public Question {
    answerItems = List.copyOf(answerItems);
    concepts = List.copyOf(concepts);
  }

  public Question updateMetadata(
      String content,
      QuestionType type,
      List<AnswerItem> answerItems,
      String shortAnswer,
      Integer shortAnswerMaxLength,
      String gradingGuide,
      int expectedTimeSeconds,
      CognitiveLevel cognitiveLevel,
      String source,
      List<String> concepts,
      Instant updatedAt) {
    return new Question(
        id,
        workspaceId,
        authorId,
        content,
        type,
        answerItems,
        shortAnswer,
        shortAnswerMaxLength,
        gradingGuide,
        expectedTimeSeconds,
        cognitiveLevel,
        source,
        concepts,
        createdAt,
        updatedAt);
  }
}
