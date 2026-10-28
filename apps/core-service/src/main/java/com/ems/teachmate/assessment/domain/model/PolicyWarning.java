package com.ems.teachmate.assessment.domain.model;

import com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackDetailLevel;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackReleaseMode;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

public enum PolicyWarning {
  WINDOW_ALREADY_CLOSED {
    @Override
    boolean appliesTo(AssessmentPolicy policy, Instant now) {
      return policy.availability(now) == PolicyAvailability.CLOSED;
    }
  },
  DURATION_EXCEEDS_WINDOW {
    @Override
    boolean appliesTo(AssessmentPolicy policy, Instant now) {
      return policy.durationSeconds() > 0 && policy.latestFullDurationStart().isEmpty();
    }
  },
  EARLY_FEEDBACK_WITH_RETAKES {
    @Override
    boolean appliesTo(AssessmentPolicy policy, Instant now) {
      return policy.maxAttempts() > 1
          && policy.feedbackReleaseMode() != FeedbackReleaseMode.AFTER_WINDOW_CLOSE
          && policy.feedbackDetailLevel() != FeedbackDetailLevel.SCORE_ONLY;
    }
  };

  abstract boolean appliesTo(AssessmentPolicy policy, Instant now);

  public static List<PolicyWarning> evaluate(AssessmentPolicy policy, Instant now) {
    return Arrays.stream(values()).filter(warning -> warning.appliesTo(policy, now)).toList();
  }
}
