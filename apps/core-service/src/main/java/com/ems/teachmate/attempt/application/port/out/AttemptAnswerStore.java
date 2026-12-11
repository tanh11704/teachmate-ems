package com.ems.teachmate.attempt.application.port.out;

import com.ems.teachmate.attempt.domain.model.AnswerValue;
import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.AttemptAnswer;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface AttemptAnswerStore {
  AttemptAnswer upsert(Attempt attempt, UUID questionId, AnswerValue answer, Instant now);

  List<AttemptAnswer> findAll(Attempt attempt);
}
