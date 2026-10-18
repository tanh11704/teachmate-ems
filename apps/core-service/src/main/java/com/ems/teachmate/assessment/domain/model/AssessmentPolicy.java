package com.ems.teachmate.assessment.domain.model;

import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyError;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

public record AssessmentPolicy(
    int durationSeconds,
    int maxAttempts,
    FeedbackReleaseMode feedbackReleaseMode,
    FeedbackDetailLevel feedbackDetailLevel,
    boolean shuffleQuestions,
    boolean shuffleAnswers,
    Instant opensAt,
    Instant closesAt,
    int reconnectGraceSeconds) {
  public enum FeedbackReleaseMode {
    AFTER_WINDOW_CLOSE,
    AFTER_FINAL_SUBMISSION,
    MANUAL_RELEASE
  }

  public enum FeedbackDetailLevel {
    SCORE_ONLY,
    SCORE_AND_CORRECTNESS,
    FULL_EXPLANATION
  }

  public AssessmentPolicy {
    if (durationSeconds < 1 || durationSeconds > 604800)
      invalid("durationSeconds", "Thời gian làm bài phải từ 1 đến 604800 giây.");
    if (maxAttempts < 1 || maxAttempts > 100)
      invalid("maxAttempts", "Số lần làm phải từ 1 đến 100.");
    if (feedbackReleaseMode == null)
      invalid("feedbackReleaseMode", "Vui lòng chọn thời điểm công bố phản hồi.");
    if (feedbackDetailLevel == null) invalid("feedbackDetailLevel", "Vui lòng chọn mức phản hồi.");
    if (opensAt == null) invalid("opensAt", "Vui lòng nhập giờ mở đề.");
    if (closesAt == null || !closesAt.isAfter(opensAt))
      invalid("closesAt", "Giờ kết thúc phải sau giờ bắt đầu.");
    if (reconnectGraceSeconds < 0 || reconnectGraceSeconds > 604800)
      invalid("reconnectGraceSeconds", "Thời gian kết nối lại phải từ 0 đến 604800 giây.");
  }

  private static void invalid(String field, String message) {
    throw new AssessmentPolicyException(
        AssessmentPolicyError.INVALID_ASSESSMENT_POLICY, field, message);
  }

  public PolicyAvailability availability(Instant now) {
    if (now.isBefore(opensAt)) return PolicyAvailability.NOT_OPEN_YET;
    return now.isBefore(closesAt) ? PolicyAvailability.OPEN : PolicyAvailability.CLOSED;
  }

  /** Non-blocking findings for a draft; publishing decides which of them become blocking. */
  public Optional<Instant> latestFullDurationStart() {
    Instant latest = closesAt.minus(Duration.ofSeconds(durationSeconds));
    return latest.isBefore(opensAt) ? Optional.empty() : Optional.of(latest);
  }

  public void requireStart(Instant now, int attemptsUsed) {
    if (attemptsUsed < 0) invalid("attemptsUsed", "Số lần đã làm không hợp lệ.");
    if (availability(now) != PolicyAvailability.OPEN)
      blocked(AssessmentPolicyError.ASSESSMENT_WINDOW_CLOSED, "Đề chưa mở hoặc đã đóng.");
    if (attemptsUsed >= maxAttempts)
      blocked(AssessmentPolicyError.ATTEMPT_LIMIT_EXCEEDED, "Đã hết số lần làm bài.");
  }

  public Instant deadline(Instant startedAt) {
    if (availability(startedAt) != PolicyAvailability.OPEN)
      blocked(AssessmentPolicyError.ASSESSMENT_WINDOW_CLOSED, "Thời điểm bắt đầu không hợp lệ.");
    Instant durationDeadline = startedAt.plusSeconds(durationSeconds);
    return durationDeadline.isBefore(closesAt) ? durationDeadline : closesAt;
  }

  /** D01: receivedAt is captured once by the server when the complete request is received. */
  public void requireSubmission(Instant receivedAt, Instant startedAt) {
    if (receivedAt.isBefore(startedAt) || receivedAt.isAfter(deadline(startedAt)))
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

  /** Returns the detail level the learner may see; callers must strip everything above it. */
  public FeedbackDetailLevel requireFeedback(Instant now, FeedbackFacts facts) {
    boolean released =
        switch (feedbackReleaseMode) {
          case AFTER_WINDOW_CLOSE -> !now.isBefore(closesAt);
          case AFTER_FINAL_SUBMISSION -> true;
          case MANUAL_RELEASE -> reached(now, facts.releasedAt());
        };
    if (!reached(now, facts.finalSubmittedAt()) || !reached(now, facts.gradedAt()) || !released)
      blocked(
          AssessmentPolicyError.FEEDBACK_NOT_AVAILABLE, "Chưa được phép xem đáp án hoặc phản hồi.");
    return feedbackDetailLevel;
  }

  private static boolean reached(Instant now, Instant moment) {
    return moment != null && !now.isBefore(moment);
  }

  private static void blocked(AssessmentPolicyError code, String message) {
    throw new AssessmentPolicyException(code, null, message);
  }
}
