package com.ems.teachmate.attempt.presentation.controller;

import com.ems.teachmate.assessment.domain.model.AssessmentType;
import com.ems.teachmate.attempt.application.port.in.AssignmentRegrades;
import com.ems.teachmate.attempt.application.port.in.AssignmentResults;
import com.ems.teachmate.attempt.application.port.in.AttemptResults;
import com.ems.teachmate.attempt.application.port.in.SubmitAttempt.Receipt;
import com.ems.teachmate.attempt.application.query.AttemptView;
import com.ems.teachmate.attempt.application.query.AttemptView.ItemView;
import com.ems.teachmate.attempt.application.query.ResultAnswer;
import com.ems.teachmate.attempt.domain.model.AnswerValue.ChoiceAnswer;
import com.ems.teachmate.attempt.domain.model.AnswerValue.ShortTextAnswer;
import com.ems.teachmate.attempt.domain.model.AnswerValue.TrueFalseAnswer;
import com.ems.teachmate.attempt.domain.model.AttemptAnswer;
import com.ems.teachmate.attempt.domain.model.AttemptReview;
import com.ems.teachmate.attempt.domain.model.AttemptStatus;
import com.ems.teachmate.attempt.domain.model.ItemOutcome;
import com.ems.teachmate.attempt.domain.model.ScoringStatus;
import com.ems.teachmate.platform.presentation.ApiResponse;
import com.ems.teachmate.questionbank.application.query.AttemptQuestionContent;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class AttemptResponses {
  private AttemptResponses() {}

  public record StudentAttemptResult(
      UUID attemptId,
      UUID assignmentId,
      String title,
      AssessmentType assessmentType,
      int attemptNumber,
      Instant submittedAt,
      ScoringStatus scoringStatus,
      AttemptResults.Feedback feedback,
      @JsonInclude(JsonInclude.Include.NON_NULL) AttemptResults.Score score,
      @JsonInclude(JsonInclude.Include.NON_NULL) List<StudentItemResult> items,
      @JsonInclude(JsonInclude.Include.NON_NULL) Instant regradedAt) {
    static StudentAttemptResult from(AttemptResults.StudentResult result) {
      return new StudentAttemptResult(
          result.attemptId(),
          result.assignmentId(),
          result.title(),
          result.assessmentType(),
          result.attemptNumber(),
          result.submittedAt(),
          result.scoringStatus(),
          result.feedback(),
          result.score(),
          result.items() == null
              ? null
              : result.items().stream().map(StudentItemResult::from).toList(),
          result.regradedAt());
    }
  }

  public record StudentItemResult(
      int position,
      UUID questionId,
      QuestionType type,
      String content,
      List<AttemptResults.Option> options,
      ScoringAnswer studentAnswer,
      ItemOutcome outcome,
      BigDecimal score,
      BigDecimal maxScore,
      @JsonInclude(JsonInclude.Include.NON_NULL) ScoringAnswer correctAnswer) {
    static StudentItemResult from(AttemptResults.StudentItem item) {
      return new StudentItemResult(
          item.position(),
          item.questionId(),
          item.type(),
          item.content(),
          item.options(),
          ScoringAnswer.from(item.studentAnswer()),
          item.outcome(),
          item.score(),
          item.maxScore(),
          ScoringAnswer.from(item.correctAnswer()));
    }
  }

  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record ScoringAnswer(String choiceKey, Map<String, Boolean> statements, String text) {
    static ScoringAnswer from(ResultAnswer answer) {
      return answer == null
          ? null
          : new ScoringAnswer(answer.choiceKey(), answer.statements(), answer.text());
    }
  }

  public record RegradePreview(
      UUID questionId,
      int fromVersion,
      int toVersion,
      ScoringAnswer oldKey,
      ScoringAnswer newKey,
      int affectedCount,
      int changedCount,
      int unchangedCount,
      List<AssignmentRegrades.PreviewRow> attempts) {
    static RegradePreview from(AssignmentRegrades.Preview preview) {
      return new RegradePreview(
          preview.questionId(),
          preview.fromVersion(),
          preview.toVersion(),
          ScoringAnswer.from(preview.oldKey()),
          ScoringAnswer.from(preview.newKey()),
          preview.affectedCount(),
          preview.changedCount(),
          preview.unchangedCount(),
          preview.attempts());
    }
  }

  public record AssignmentResultList(
      AssignmentResults.FeedbackRelease release, List<AssignmentResults.Summary> attempts) {
    static AssignmentResultList from(AssignmentResults.Listing listing) {
      return new AssignmentResultList(listing.release(), listing.attempts());
    }
  }

  public record AssignmentAttemptResult(
      UUID attemptId,
      UUID assignmentId,
      AssignmentResults.Student student,
      int attemptNumber,
      Instant submittedAt,
      ScoringStatus scoringStatus,
      Integer scoreVersion,
      String ruleset,
      BigDecimal autoScore,
      BigDecimal maxScore,
      BigDecimal finalScore,
      List<GraderItemResult> items) {
    static AssignmentAttemptResult from(AssignmentResults.Detail detail) {
      return new AssignmentAttemptResult(
          detail.attemptId(),
          detail.assignmentId(),
          detail.student(),
          detail.attemptNumber(),
          detail.submittedAt(),
          detail.scoringStatus(),
          detail.scoreVersion(),
          detail.ruleset(),
          detail.autoScore(),
          detail.maxScore(),
          detail.finalScore(),
          detail.items().stream().map(GraderItemResult::from).toList());
    }
  }

  public record GraderItemResult(
      int position,
      UUID questionId,
      int questionVersion,
      QuestionType type,
      ScoringAnswer rawAnswer,
      String normalizedAnswer,
      ItemOutcome outcome,
      BigDecimal score,
      BigDecimal maxScore,
      ScoringAnswer correctAnswer,
      String gradingGuide,
      int scoreVersion,
      int keyVersion) {
    static GraderItemResult from(AssignmentResults.GraderItem item) {
      return new GraderItemResult(
          item.position(),
          item.questionId(),
          item.questionVersion(),
          item.type(),
          ScoringAnswer.from(item.rawAnswer()),
          item.normalizedAnswer(),
          item.outcome(),
          item.score(),
          item.maxScore(),
          ScoringAnswer.from(item.correctAnswer()),
          item.gradingGuide(),
          item.scoreVersion(),
          item.keyVersion());
    }
  }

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
