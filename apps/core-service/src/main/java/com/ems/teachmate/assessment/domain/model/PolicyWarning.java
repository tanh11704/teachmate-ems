package com.ems.teachmate.assessment.domain.model;

import com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackDetailLevel;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackReleaseMode;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

public enum PolicyWarning {
  UNSEEN_ONLY_MAY_REDUCE_COVERAGE {
    @Override
    boolean appliesTo(AssessmentPolicy policy, Instant now) {
      return policy.repetition().mode() == RepetitionPolicy.RepetitionMode.UNSEEN_ONLY;
    }
  },
  PREVIOUSLY_INCORRECT_NEEDS_HISTORY {
    @Override
    boolean appliesTo(AssessmentPolicy policy, Instant now) {
      return policy.repetition().mode() == RepetitionPolicy.RepetitionMode.PREVIOUSLY_INCORRECT;
    }
  },
  MIXED_RATIO_MAY_REDUCE_COVERAGE {
    @Override
    boolean appliesTo(AssessmentPolicy policy, Instant now) {
      return policy.repetition().mode() == RepetitionPolicy.RepetitionMode.MIXED;
    }
  },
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
