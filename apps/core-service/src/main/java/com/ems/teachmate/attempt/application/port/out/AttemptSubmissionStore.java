package com.ems.teachmate.attempt.application.port.out;

import com.ems.teachmate.attempt.application.port.in.SubmitAttempt.Receipt;
import com.ems.teachmate.attempt.domain.model.Attempt;
import java.util.Optional;
import java.util.UUID;

public interface AttemptSubmissionStore {
  record Submission(UUID key, String payloadHash, Receipt receipt) {}

  Optional<Submission> find(Attempt attempt);

  void insert(Attempt attempt, Submission submission);
}
