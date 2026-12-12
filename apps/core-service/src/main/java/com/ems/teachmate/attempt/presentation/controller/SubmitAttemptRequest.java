package com.ems.teachmate.attempt.presentation.controller;

import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

public record SubmitAttemptRequest(JsonNode answerVersions) {
  @JsonAnySetter
  void rejectUnknownField(String name, JsonNode value) {
    throw new IllegalArgumentException("Unexpected submission field");
  }

  Map<UUID, Integer> versions() {
    if (answerVersions == null || !answerVersions.isObject() || answerVersions.size() > 200) {
      throw invalidVersions();
    }
    Map<UUID, Integer> versions = new HashMap<>();
    for (Map.Entry<String, JsonNode> entry : answerVersions.properties()) {
      UUID questionId = parseUuid(entry.getKey());
      JsonNode value = entry.getValue();
      if (questionId == null
          || !value.isIntegralNumber()
          || !value.canConvertToInt()
          || value.intValue() < 1
          || versions.putIfAbsent(questionId, value.intValue()) != null) {
        throw invalidVersions();
      }
    }
    return Map.copyOf(versions);
  }

  static UUID key(String value) {
    UUID key = parseUuid(value);
    if (key == null) throw new AttemptException(AttemptError.SUBMISSION_KEY_INVALID);
    return key;
  }

  private static UUID parseUuid(String value) {
    if (value == null || value.length() != 36) return null;
    try {
      UUID id = UUID.fromString(value);
      return id.toString().equalsIgnoreCase(value) ? id : null;
    } catch (IllegalArgumentException invalid) {
      return null;
    }
  }

  private static AttemptException invalidVersions() {
    return new AttemptException(AttemptError.SUBMISSION_INVALID, "/answerVersions");
  }
}
