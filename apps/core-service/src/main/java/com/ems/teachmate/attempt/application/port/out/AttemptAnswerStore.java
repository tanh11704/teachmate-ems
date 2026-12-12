package com.ems.teachmate.attempt.application.port.out;

import com.ems.teachmate.attempt.domain.model.AnswerValue;
import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.AttemptAnswer;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AttemptAnswerStore {
  Optional<AttemptAnswer> writeIfVersion(
      Attempt attempt, UUID questionId, int expectedVersion, AnswerValue answer, Instant now);

  Optional<AttemptAnswer> find(Attempt attempt, UUID questionId);

  List<AttemptAnswer> findAll(Attempt attempt);
}
