package com.ems.teachmate.attempt.application.service;

import com.ems.teachmate.assessment.application.port.in.AttemptPolicyEnforcement;
import com.ems.teachmate.assessment.application.port.in.AttemptStartSource;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyError;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackDetailLevel;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackReleaseMode;
import com.ems.teachmate.assessment.domain.model.FeedbackFacts;
import com.ems.teachmate.assessment.domain.model.PolicySnapshot;
import com.ems.teachmate.attempt.application.port.out.FeedbackReleaseStore;
import com.ems.teachmate.attempt.application.port.out.FeedbackReleaseStore.Release;
import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.AttemptScore;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class AttemptFeedbackGate {
  private final AttemptStartSource source;
  private final AttemptPolicyEnforcement enforcement;
  private final FeedbackReleaseStore releases;

  PolicySnapshot policy(Attempt attempt) {
    return source
        .policyVersion(attempt.workspaceId(), attempt.assessmentId(), attempt.policyVersion())
        .orElseThrow(() -> new AttemptException(AttemptError.ATTEMPT_SNAPSHOT_UNAVAILABLE))
        .withWindow(attempt.windowOpensAt(), attempt.windowClosesAt());
  }

  FeedbackDetailLevel availableLevel(
      Attempt attempt, PolicySnapshot policy, Instant submittedAt, AttemptScore score) {
    Instant releasedAt =
        policy.policy().feedbackReleaseMode() == FeedbackReleaseMode.MANUAL_RELEASE
            ? releases
                .find(attempt.workspaceId(), attempt.assignmentId())
                .map(Release::releasedAt)
                .orElse(null)
            : null;
    try {
      return enforcement.feedback(
          policy,
          new FeedbackFacts(submittedAt, score == null ? null : score.gradedAt(), releasedAt));
    } catch (AssessmentPolicyException failure) {
      if (failure.error() != AssessmentPolicyError.FEEDBACK_NOT_AVAILABLE) throw failure;
      return null;
    }
  }
}
