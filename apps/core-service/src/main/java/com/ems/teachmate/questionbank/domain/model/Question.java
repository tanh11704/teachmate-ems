package com.ems.teachmate.questionbank.domain.model;

import com.ems.teachmate.questionbank.domain.exception.QuestionNotReadyException;
import com.ems.teachmate.questionbank.domain.exception.QuestionVersionConflictException;
import com.ems.teachmate.questionbank.domain.service.QuestionAnswerPolicy;
import com.ems.teachmate.questionbank.domain.service.QuestionLifecyclePolicy;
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
    String subject,
    int expectedTimeSeconds,
    CognitiveLevel cognitiveLevel,
    QuestionLifecycle lifecycle,
    QuestionVisibility visibility,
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
  public Question {
    answerItems = List.copyOf(answerItems);
    concepts = List.copyOf(concepts);
  }

  public boolean isReadableBy(UUID accountId) {
    return visibility != QuestionVisibility.LICENSED
        && (visibility != QuestionVisibility.PRIVATE || authorId.equals(accountId));
  }

  public void requirePublishableVersion(int expectedVersion) {
    if (version != expectedVersion) throw new QuestionVersionConflictException();
    if (!distributable()) throw new QuestionNotReadyException();
    QuestionAnswerPolicy.validate(
        type, answerItems, shortAnswer, shortAnswerMaxLength, gradingGuide);
  }

  public boolean distributable() {
    return QuestionLifecyclePolicy.isDistributable(this);
  }

  public Question transitionTo(QuestionLifecycle target, Instant updatedAt) {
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
        subject,
        expectedTimeSeconds,
        cognitiveLevel,
        target,
        visibility,
        source,
        sourceDocument,
        sourceVersion,
        sourceExam,
        importBatch,
        sourcePage,
        version + 1,
        concepts,
        createdAt,
        updatedAt);
  }

  public Question updateMetadata(
      String content,
      QuestionType type,
      List<AnswerItem> answerItems,
      String shortAnswer,
      Integer shortAnswerMaxLength,
      String gradingGuide,
      String subject,
      int expectedTimeSeconds,
      CognitiveLevel cognitiveLevel,
      QuestionVisibility visibility,
      String source,
      String sourceDocument,
      String sourceVersion,
      String sourceExam,
      String importBatch,
      Integer sourcePage,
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
        subject,
        expectedTimeSeconds,
        cognitiveLevel,
        lifecycle,
        visibility,
        source,
        sourceDocument,
        sourceVersion,
        sourceExam,
        importBatch,
        sourcePage,
        version + 1,
        concepts,
        createdAt,
        updatedAt);
  }
}
