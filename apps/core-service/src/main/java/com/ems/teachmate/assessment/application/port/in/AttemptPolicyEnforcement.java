package com.ems.teachmate.assessment.application.port.in;

import com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackDetailLevel;
import com.ems.teachmate.assessment.domain.model.FeedbackFacts;
import com.ems.teachmate.assessment.domain.model.PolicySnapshot;
import java.time.Instant;

public interface AttemptPolicyEnforcement {
  StartDecision start(PolicySnapshot snapshot, int attemptsUsed);

  void submit(PolicySnapshot snapshot, Instant startedAt, Instant receivedAt);

  void reconnect(PolicySnapshot snapshot, Instant startedAt, Instant disconnectedAt);

  FeedbackDetailLevel feedback(PolicySnapshot snapshot, FeedbackFacts facts);

  record StartDecision(int policyVersion, Instant startedAt, Instant deadline) {}
}
