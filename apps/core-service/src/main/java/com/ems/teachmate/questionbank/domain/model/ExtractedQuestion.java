package com.ems.teachmate.questionbank.domain.model;

import java.util.*;
import java.util.function.UnaryOperator;

public record ExtractedQuestion(
    String content,
    QuestionType type,
    List<AnswerItem> answerItems,
    String shortAnswer,
    Integer shortAnswerMaxLength,
    String gradingGuide,
    String subject,
    Integer expectedTimeSeconds,
    CognitiveLevel cognitiveLevel,
    List<String> concepts,
    Map<String, Double> confidence,
    List<String> unresolved,
    String duplicateOf,
    UUID savedQuestionId,
    String sourceRef,
    String section,
    Integer pageStart,
    Integer pageEnd,
    boolean pageEstimated,
    CandidateStatus status,
    List<UUID> conceptIds,
    UUID primaryConceptId) {
  public static final List<String> FIELDS =
      List.of("content", "type", "options", "mediaFormula", "answer", "taxonomy");

  public ExtractedQuestion {
    answerItems = answerItems == null ? List.of() : List.copyOf(answerItems);
    concepts = concepts == null ? List.of() : List.copyOf(concepts);
    conceptIds = conceptIds == null ? List.of() : List.copyOf(conceptIds);
    confidence = confidence == null ? Map.of() : Map.copyOf(confidence);
    unresolved = unresolved == null ? FIELDS : List.copyOf(unresolved);
    status =
        status == null
            ? (savedQuestionId == null ? CandidateStatus.PENDING : CandidateStatus.VERIFIED)
            : status;
  }

  public ExtractedQuestion(
      String content,
      QuestionType type,
      List<AnswerItem> items,
      String answer,
      Integer max,
      String guide,
      String subject,
      Integer seconds,
      CognitiveLevel level,
      List<String> concepts,
      Map<String, Double> scores,
      List<String> unresolved,
      String duplicate,
      UUID saved) {
    this(
        content,
        type,
        items,
        answer,
        max,
        guide,
        subject,
        seconds,
        level,
        concepts,
        scores,
        unresolved,
        duplicate,
        saved,
        null,
        null,
        null,
        null,
        true,
        saved == null ? CandidateStatus.PENDING : CandidateStatus.VERIFIED,
        List.of(),
        null);
  }

  public ExtractedQuestion text(UnaryOperator<String> rewrite) {
    return new ExtractedQuestion(
        rewrite.apply(content),
        type,
        answerItems.stream()
            .map(i -> new AnswerItem(i.itemKey(), rewrite.apply(i.content()), i.correct()))
            .toList(),
        shortAnswer,
        shortAnswerMaxLength,
        rewrite.apply(gradingGuide),
        subject,
        expectedTimeSeconds,
        cognitiveLevel,
        concepts,
        confidence,
        unresolved,
        duplicateOf,
        savedQuestionId,
        sourceRef,
        section,
        pageStart,
        pageEnd,
        pageEstimated,
        status,
        conceptIds,
        primaryConceptId);
  }

  public ExtractedQuestion reviewed(UUID id) {
    return copy(
        subject,
        cognitiveLevel,
        concepts,
        confidence,
        unresolved,
        duplicateOf,
        id,
        CandidateStatus.VERIFIED);
  }

  public ExtractedQuestion discarded() {
    return copy(
        subject,
        cognitiveLevel,
        concepts,
        confidence,
        unresolved,
        duplicateOf,
        null,
        CandidateStatus.DISCARDED);
  }

  public ExtractedQuestion duplicate(String duplicate) {
    return copy(
        subject,
        cognitiveLevel,
        concepts,
        confidence,
        unresolved,
        duplicate,
        savedQuestionId,
        status);
  }

  public ExtractedQuestion taxonomy(String subject, CognitiveLevel level, List<String> concepts) {
    ArrayList<String> fields = new ArrayList<>(unresolved);
    fields.remove("taxonomy");
    HashMap<String, Double> scores = new HashMap<>(confidence);
    scores.put("taxonomy", 1.0);
    scores.put("subject", 1.0);
    return copy(subject, level, concepts, scores, fields, duplicateOf, savedQuestionId, status);
  }

  public ExtractedQuestion conceptMapping(List<UUID> ids, UUID primary) {
    ArrayList<String> fields = new ArrayList<>(unresolved);
    HashMap<String, Double> scores = new HashMap<>(confidence);
    if (subject != null && cognitiveLevel != null) {
      fields.remove("taxonomy");
      scores.put("taxonomy", 1.0);
    }
    return new ExtractedQuestion(
        content,
        type,
        answerItems,
        shortAnswer,
        shortAnswerMaxLength,
        gradingGuide,
        subject,
        expectedTimeSeconds,
        cognitiveLevel,
        concepts,
        scores,
        fields,
        duplicateOf,
        savedQuestionId,
        sourceRef,
        section,
        pageStart,
        pageEnd,
        pageEstimated,
        status,
        ids,
        primary);
  }

  private ExtractedQuestion copy(
      String subject,
      CognitiveLevel level,
      List<String> concepts,
      Map<String, Double> scores,
      List<String> fields,
      String duplicate,
      UUID id,
      CandidateStatus status) {
    return new ExtractedQuestion(
        content,
        type,
        answerItems,
        shortAnswer,
        shortAnswerMaxLength,
        gradingGuide,
        subject,
        expectedTimeSeconds,
        level,
        concepts,
        scores,
        fields,
        duplicate,
        id,
        sourceRef,
        section,
        pageStart,
        pageEnd,
        pageEstimated,
        status,
        conceptIds,
        primaryConceptId);
  }
}
