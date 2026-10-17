package com.ems.teachmate.assessment.application.port.in;

import com.ems.teachmate.assessment.domain.model.PolicySnapshot;
import java.time.Instant;

public interface AttemptPolicyEnforcement {
  StartDecision start(PolicySnapshot snapshot, int attemptsUsed);

  void submit(PolicySnapshot snapshot, Instant startedAt);

  void reconnect(PolicySnapshot snapshot, Instant startedAt, Instant disconnectedAt);

  void feedback(PolicySnapshot snapshot, Instant submittedAt);

  record StartDecision(int policyVersion, Instant startedAt, Instant deadline) {}
}
