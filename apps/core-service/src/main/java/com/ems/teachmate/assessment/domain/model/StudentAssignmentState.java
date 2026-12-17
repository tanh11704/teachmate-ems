package com.ems.teachmate.assessment.domain.model;

import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyError;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import java.time.Instant;

public enum StudentAssignmentState {
  UPCOMING,
  OPEN,
  COMPLETED,
  MISSED;

  public static StudentAssignmentState of(
      Instant opensAt,
      Instant closesAt,
      int maxAttempts,
      int attemptsUsed,
      boolean resumable,
      Instant now) {
    if (attemptsUsed < 0)
      throw new AssessmentPolicyException(
          AssessmentPolicyError.INVALID_ASSESSMENT_POLICY, "attemptsUsed");
    if (now.isBefore(opensAt)) return UPCOMING;
    if (resumable) return OPEN;
    if (!now.isBefore(closesAt)) return attemptsUsed == 0 ? MISSED : COMPLETED;
    return attemptsUsed < maxAttempts ? OPEN : COMPLETED;
  }

  public boolean startable() {
    return this == OPEN;
  }

  public static int remaining(int maxAttempts, int attemptsUsed) {
    return Math.max(0, maxAttempts - attemptsUsed);
  }
}
