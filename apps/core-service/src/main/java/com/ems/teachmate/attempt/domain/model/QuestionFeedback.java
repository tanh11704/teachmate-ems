package com.ems.teachmate.attempt.domain.model;

import java.time.Instant;
import java.util.UUID;

public record QuestionFeedback(
    UUID id,
    UUID attemptId,
    UUID questionId,
    UUID studentId,
    int position,
    Category category,
    String comment,
    Status status,
    Instant createdAt,
    Instant closedAt,
    UUID closedBy,
    String closeNote,
    UUID regradeId) {
  public enum Category {
    WRONG_ANSWER_KEY,
    UNCLEAR_CONTENT,
    CONTENT_ERROR,
    OTHER
  }

  public enum Status {
    OPEN,
    RESOLVED,
    DISMISSED
  }
}
