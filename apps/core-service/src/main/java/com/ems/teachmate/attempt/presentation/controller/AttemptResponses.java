package com.ems.teachmate.attempt.presentation.controller;

import com.ems.teachmate.assessment.domain.model.AssessmentType;
import com.ems.teachmate.attempt.application.query.AttemptView;
import com.ems.teachmate.attempt.application.query.AttemptView.ItemView;
import com.ems.teachmate.attempt.domain.model.AttemptStatus;
import com.ems.teachmate.questionbank.application.query.AttemptQuestionContent;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class AttemptResponses {
  private AttemptResponses() {}

  public record StudentAttempt(
      UUID attemptId,
      UUID assignmentId,
      int attemptNumber,
      int maxAttempts,
      AttemptStatus status,
      Instant startedAt,
      Instant deadline,
      Instant serverTime,
      int durationSeconds,
      String title,
      AssessmentType assessmentType,
      List<StudentAttemptItem> items) {

    static StudentAttempt from(AttemptView view) {
      return new StudentAttempt(
          view.attemptId(),
          view.assignmentId(),
          view.attemptNumber(),
          view.maxAttempts(),
          view.status(),
          view.startedAt(),
          view.deadline(),
          view.serverTime(),
          view.durationSeconds(),
          view.title(),
          view.assessmentType(),
          view.items().stream().map(StudentAttemptItem::from).toList());
    }
  }

  public record StudentAttemptItem(
      int position,
      UUID questionId,
      QuestionType type,
      String content,
      List<StudentAttemptOption> options,
      Integer shortAnswerMaxLength,
      int expectedTimeSeconds) {

    private static StudentAttemptItem from(ItemView item) {
      AttemptQuestionContent question = item.question();
      return new StudentAttemptItem(
          item.position(),
          question.questionId(),
          question.type(),
          question.content(),
          question.answerItems().stream()
              .map(option -> new StudentAttemptOption(option.itemKey(), option.content()))
              .toList(),
          question.shortAnswerMaxLength(),
          question.expectedTimeSeconds());
    }
  }

  public record StudentAttemptOption(String itemKey, String content) {}
}
