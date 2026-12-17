package com.ems.teachmate.attempt.presentation.controller;

import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import tools.jackson.databind.JsonNode;

record ToggleAttemptReviewRequest(JsonNode enabled) {
  @JsonAnySetter
  void rejectUnknownField(String name, JsonNode value) {
    throw new IllegalArgumentException("Unexpected review field");
  }

  boolean value() {
    if (enabled == null || !enabled.isBoolean()) {
      throw new AttemptException(AttemptError.REVIEW_INVALID, "/enabled");
    }
    return enabled.asBoolean();
  }
}
