package com.ems.teachmate.assessment.domain.model;

import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyError;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import java.time.Instant;

public record AssessmentPolicy(
    int durationSeconds,
    int maxAttempts,
    FeedbackMode feedbackMode,
    boolean shuffleQuestions,
    boolean shuffleAnswers,
    Instant opensAt,
    Instant closesAt,
    int reconnectGraceSeconds) {
  public enum FeedbackMode {
    HIDDEN,
    AFTER_SUBMIT,
    AFTER_WINDOW
  }

  public AssessmentPolicy {
    if (durationSeconds < 1 || durationSeconds > 604800) invalid("durationSeconds");
    if (maxAttempts < 1 || maxAttempts > 100) invalid("maxAttempts");
    if (feedbackMode == null) invalid("feedbackMode");
    if (opensAt == null) invalid("opensAt");
    if (closesAt == null || !closesAt.isAfter(opensAt)) invalid("closesAt");
    if (reconnectGraceSeconds < 0 || reconnectGraceSeconds > 604800)
      invalid("reconnectGraceSeconds");
  }

  private static void invalid(String field) {
    throw new AssessmentPolicyException(
        AssessmentPolicyError.INVALID_ASSESSMENT_POLICY,
        field,
        "Cấu hình không hợp lệ; giờ kết thúc phải sau giờ bắt đầu.");
  }

  public void requireStart(Instant now, int attemptsUsed) {
    if (attemptsUsed < 0) invalid("attemptsUsed");
    if (now.isBefore(opensAt) || !now.isBefore(closesAt))
      blocked(AssessmentPolicyError.ASSESSMENT_WINDOW_CLOSED, "Đề chưa mở hoặc đã đóng.");
    if (attemptsUsed >= maxAttempts)
      blocked(AssessmentPolicyError.ATTEMPT_LIMIT_EXCEEDED, "Đã hết số lần làm bài.");
  }

  public Instant deadline(Instant startedAt) {
    if (startedAt.isBefore(opensAt) || !startedAt.isBefore(closesAt))
      blocked(AssessmentPolicyError.ASSESSMENT_WINDOW_CLOSED, "Thời điểm bắt đầu không hợp lệ.");
    Instant durationDeadline = startedAt.plusSeconds(durationSeconds);
    return durationDeadline.isBefore(closesAt) ? durationDeadline : closesAt;
  }

  public void requireSubmission(Instant now, Instant startedAt) {
    if (now.isBefore(startedAt) || now.isAfter(deadline(startedAt)))
      blocked(AssessmentPolicyError.ATTEMPT_DEADLINE_PASSED, "Đã hết thời gian làm bài.");
  }

  public void requireReconnect(Instant now, Instant startedAt, Instant disconnectedAt) {
    requireSubmission(now, startedAt);
    if (disconnectedAt.isBefore(startedAt)
        || disconnectedAt.isAfter(now)
        || reconnectGraceSeconds == 0
        || now.isAfter(disconnectedAt.plusSeconds(reconnectGraceSeconds)))
      blocked(AssessmentPolicyError.RECONNECT_EXPIRED, "Đã hết thời gian kết nối lại.");
  }

  public void requireFeedback(Instant now, Instant submittedAt) {
    boolean submitted = submittedAt != null && !now.isBefore(submittedAt);
    if (!submitted
        || feedbackMode == FeedbackMode.HIDDEN
        || (feedbackMode == FeedbackMode.AFTER_WINDOW && now.isBefore(closesAt)))
      blocked(
          AssessmentPolicyError.FEEDBACK_NOT_AVAILABLE, "Chưa được phép xem đáp án hoặc phản hồi.");
  }

  private static void blocked(AssessmentPolicyError code, String message) {
    throw new AssessmentPolicyException(code, null, message);
  }
}
