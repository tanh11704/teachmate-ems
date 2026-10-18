package com.ems.teachmate.assessment.application.service;

import com.ems.teachmate.assessment.application.port.in.AttemptPolicyEnforcement;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackDetailLevel;
import com.ems.teachmate.assessment.domain.model.FeedbackFacts;
import com.ems.teachmate.assessment.domain.model.PolicySnapshot;
import java.time.Clock;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

@Service
public class AttemptPolicyService implements AttemptPolicyEnforcement {
  private final Clock clock;

  public AttemptPolicyService(@Qualifier("assessmentClock") Clock clock) {
    this.clock = clock;
  }

  @Override
  public StartDecision start(PolicySnapshot snapshot, int attemptsUsed) {
    Instant now = clock.instant();
    snapshot.policy().requireStart(now, attemptsUsed);
    return new StartDecision(snapshot.version(), now, snapshot.policy().deadline(now));
  }

  @Override
  public void submit(PolicySnapshot snapshot, Instant startedAt, Instant receivedAt) {
    snapshot.policy().requireSubmission(receivedAt, startedAt);
  }

  @Override
  public void reconnect(PolicySnapshot snapshot, Instant startedAt, Instant disconnectedAt) {
    snapshot.policy().requireReconnect(clock.instant(), startedAt, disconnectedAt);
  }

  @Override
  public FeedbackDetailLevel feedback(PolicySnapshot snapshot, FeedbackFacts facts) {
    return snapshot.policy().requireFeedback(clock.instant(), facts);
  }
}
