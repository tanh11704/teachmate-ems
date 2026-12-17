package com.ems.teachmate.attempt.application.query;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public record FinalizedItemResult(
    UUID attemptId,
    UUID questionId,
    int questionVersion,
    String choiceKey,
    Map<String, Boolean> statements,
    boolean correct,
    BigDecimal score,
    BigDecimal maxScore,
    boolean eligible,
    Instant finalizedAt,
    int scoreVersion) {

  public FinalizedItemResult {
    Map<String, Boolean> answeredStatements = new HashMap<>(statements);
    answeredStatements.values().removeIf(value -> value == null);
    statements = Map.copyOf(answeredStatements);
  }
}
