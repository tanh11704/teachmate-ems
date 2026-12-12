package com.ems.teachmate.attempt.presentation.controller;

import com.ems.teachmate.assessment.domain.model.AssessmentType;
import com.ems.teachmate.attempt.application.port.in.SubmitAttempt.Receipt;
import com.ems.teachmate.attempt.application.query.AttemptView;
import com.ems.teachmate.attempt.application.query.AttemptView.ItemView;
import com.ems.teachmate.attempt.domain.model.AnswerValue.ChoiceAnswer;
import com.ems.teachmate.attempt.domain.model.AnswerValue.ShortTextAnswer;
import com.ems.teachmate.attempt.domain.model.AnswerValue.TrueFalseAnswer;
import com.ems.teachmate.attempt.domain.model.AttemptAnswer;
import com.ems.teachmate.attempt.domain.model.AttemptReview;
import com.ems.teachmate.attempt.domain.model.AttemptStatus;
import com.ems.teachmate.platform.presentation.ApiResponse;
import com.ems.teachmate.questionbank.application.query.AttemptQuestionContent;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class AttemptResponses {
  private AttemptResponses() {}

  public record StudentAttemptReceipt(UUID attemptId, AttemptStatus status, Instant submittedAt) {
    static ApiResponse<StudentAttemptReceipt> response(Receipt receipt) {
      return ApiResponse.ok(
          new StudentAttemptReceipt(
              receipt.attemptId(), AttemptStatus.SUBMITTED, receipt.submittedAt()),
          new ApiResponse.Meta(receipt.submittedAt(), receipt.correlationId()));
    }
  }

  public record StudentAttempt(
      UUID attemptId,
      UUID assignmentId,
      int attemptNumber,
      int maxAttempts,
      AttemptStatus status,
      Instant startedAt,
      Instant deadline,
      boolean deadlineExtendedBeyondClose,
      Instant serverTime,
      int durationSeconds,
      String title,
      AssessmentType assessmentType,
      StudentAttemptReview review,
      List<StudentAttemptItem> items,
      @JsonInclude(JsonInclude.Include.NON_NULL) Instant submittedAt) {

    static StudentAttempt from(AttemptView view) {
      return new StudentAttempt(
          view.attemptId(),
          view.assignmentId(),
          view.attemptNumber(),
          view.maxAttempts(),
          view.status(),
          view.startedAt(),
          view.deadline(),
          view.deadlineExtendedBeyondClose(),
          view.serverTime(),
          view.durationSeconds(),
          view.title(),
          view.assessmentType(),
          StudentAttemptReview.from(view.review()),
          view.items().stream().map(StudentAttemptItem::from).toList(),
          view.submittedAt());
    }
  }

  public record StudentAttemptReview(boolean open, List<UUID> flaggedQuestionIds) {
    static StudentAttemptReview from(AttemptReview review) {
      return new StudentAttemptReview(review.open(), review.flaggedQuestionIds());
    }
  }

  public record StudentAttemptItem(
      int position,
      UUID questionId,
      QuestionType type,
      String content,
      List<StudentAttemptOption> options,
      Integer shortAnswerMaxLength,
      int expectedTimeSeconds,
      int answerVersion,
      @JsonInclude(JsonInclude.Include.ALWAYS) StudentAttemptAnswer answer) {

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
          question.expectedTimeSeconds(),
          item.answer() == null ? 0 : item.answer().version(),
          item.answer() == null || item.answer().answer() == null
              ? null
              : StudentAttemptAnswer.from(item.answer()));
    }
  }

  public record StudentAttemptOption(String itemKey, String content) {}

  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record StudentAttemptAnswer(
      UUID questionId,
      String selectedKey,
      Map<String, Boolean> statements,
      String text,
      int version,
      Instant updatedAt) {

    static StudentAttemptAnswer from(AttemptAnswer saved) {
      return new StudentAttemptAnswer(
          saved.questionId(),
          saved.answer() instanceof ChoiceAnswer choice ? choice.selectedKey() : null,
          saved.answer() instanceof TrueFalseAnswer values ? values.statements() : null,
          saved.answer() instanceof ShortTextAnswer draft ? draft.text() : null,
          saved.version(),
          saved.updatedAt());
    }
  }
}
