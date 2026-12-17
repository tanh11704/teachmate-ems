package com.ems.teachmate.attempt.application.query;

import com.ems.teachmate.assessment.domain.model.AssessmentType;
import com.ems.teachmate.attempt.domain.model.AttemptAnswer;
import com.ems.teachmate.attempt.domain.model.AttemptReview;
import com.ems.teachmate.attempt.domain.model.AttemptStatus;
import com.ems.teachmate.questionbank.application.query.AttemptQuestionContent;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record AttemptView(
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
    AttemptReview review,
    List<ItemView> items,
    Instant submittedAt) {
  public AttemptView {
    items = List.copyOf(items);
  }

  public record ItemView(int position, AttemptQuestionContent question, AttemptAnswer answer) {}
}
