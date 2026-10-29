package com.ems.teachmate.questionbank.application.query;

import com.ems.teachmate.questionbank.domain.model.*;
import java.util.*;

public record SelectableQuestion(
    UUID questionId,
    int version,
    int latestVersion,
    Eligibility eligibility,
    String content,
    QuestionType type,
    List<PreviewOption> options,
    Integer shortAnswerMaxLength,
    String subject,
    CognitiveLevel cognitiveLevel,
    int expectedTimeSeconds,
    List<String> concepts) {
  public enum Eligibility {
    ELIGIBLE,
    NOT_FOUND,
    NOT_READY,
    LICENSE_REQUIRED,
    VERSION_OUTDATED
  }

  public record PreviewOption(String itemKey, String content) {}

  public static SelectableQuestion unavailable(
      QuestionVersionRef ref, int latest, Eligibility eligibility) {
    return new SelectableQuestion(
        ref.questionId(),
        ref.version(),
        latest,
        eligibility,
        null,
        null,
        null,
        null,
        null,
        null,
        0,
        null);
  }

  public static SelectableQuestion eligible(Question question, int latest) {
    return new SelectableQuestion(
        question.id(),
        question.version(),
        latest,
        Eligibility.ELIGIBLE,
        question.content(),
        question.type(),
        question.answerItems().stream()
            .map(a -> new PreviewOption(a.itemKey(), a.content()))
            .toList(),
        question.shortAnswerMaxLength(),
        question.subject(),
        question.cognitiveLevel(),
        question.expectedTimeSeconds(),
        question.concepts());
  }
}
