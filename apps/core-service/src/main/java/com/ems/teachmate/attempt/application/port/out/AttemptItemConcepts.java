package com.ems.teachmate.attempt.application.port.out;

import com.ems.teachmate.attempt.application.port.in.ScoredAttemptEvidence.Concept;
import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.ItemResult;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface AttemptItemConcepts {
  Map<UUID, List<Concept>> forSubmittedAttempt(
      Attempt attempt, List<ItemResult> items, String correlationId);
}
