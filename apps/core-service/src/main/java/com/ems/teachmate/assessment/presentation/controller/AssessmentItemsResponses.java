package com.ems.teachmate.assessment.presentation.controller;

import com.ems.teachmate.assessment.application.query.*;
import java.math.BigDecimal;
import java.util.*;

public final class AssessmentItemsResponses {
  private AssessmentItemsResponses() {}

  public record AssessmentItemsResponse(
      UUID assessmentId,
      int itemsVersion,
      int itemCount,
      BigDecimal totalPoints,
      int totalExpectedTimeSeconds,
      List<AssessmentItemResponse> items) {}

  public record AssessmentItemResponse(
      int position,
      UUID questionId,
      int questionVersion,
      int latestQuestionVersion,
      BigDecimal points,
      CatalogQuestion.Eligibility eligibility,
      QuestionResponse question) {}

  public static AssessmentItemsResponse from(CompositionView view) {
    return new AssessmentItemsResponse(
        view.assessmentId(),
        view.itemsVersion(),
        view.itemCount(),
        view.totalPoints(),
        view.totalExpectedTimeSeconds(),
        view.items().stream()
            .map(
                row ->
                    new AssessmentItemResponse(
                        row.position(),
                        row.item().questionId(),
                        row.item().questionVersion(),
                        row.question().latestVersion(),
                        row.item().points(),
                        row.question().eligibility(),
                        preview(row.question().question())))
            .toList());
  }

  public record QuestionResponse(
      String content,
      String type,
      List<OptionResponse> options,
      Integer shortAnswerMaxLength,
      String subject,
      String cognitiveLevel,
      int expectedTimeSeconds,
      List<String> concepts) {}

  public record OptionResponse(String itemKey, String content) {}

  private static QuestionResponse preview(CatalogQuestion.Preview question) {
    if (question == null) return null;
    return new QuestionResponse(
        question.content(),
        question.type(),
        question.options().stream()
            .map(option -> new OptionResponse(option.itemKey(), option.content()))
            .toList(),
        question.shortAnswerMaxLength(),
        question.subject(),
        question.cognitiveLevel(),
        question.expectedTimeSeconds(),
        question.concepts());
  }
}
