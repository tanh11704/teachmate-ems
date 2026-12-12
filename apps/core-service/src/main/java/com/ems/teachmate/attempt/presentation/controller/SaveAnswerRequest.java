package com.ems.teachmate.attempt.presentation.controller;

import com.ems.teachmate.attempt.application.port.in.AttemptAnswers.AnswerCommand;
import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import java.util.HashMap;
import java.util.Map;
import tools.jackson.databind.JsonNode;

// Read JSON types directly so Jackson cannot coerce strings or numbers into booleans.
public record SaveAnswerRequest(
    JsonNode expectedVersion, JsonNode selectedKey, JsonNode statements, JsonNode text) {

  @JsonAnySetter
  void rejectUnknownField(String name, JsonNode value) {
    throw new IllegalArgumentException("Unexpected answer field");
  }

  AnswerCommand command() {
    return new AnswerCommand(
        expectedVersion != null && expectedVersion.isIntegralNumber()
            ? parseVersion(expectedVersion.asString())
            : null,
        string(selectedKey, 8, "/selectedKey"),
        booleanMap(statements),
        string(text, 32, "/text"));
  }

  static Integer parseVersion(String value) {
    try {
      return value == null ? null : Integer.valueOf(value);
    } catch (NumberFormatException invalid) {
      return null;
    }
  }

  private static String string(JsonNode value, int maxLength, String field) {
    if (value == null) return null;
    if (!value.isString() || value.asString().length() > maxLength) throw invalid(field);
    return value.asString();
  }

  private static Map<String, Boolean> booleanMap(JsonNode value) {
    if (value == null) return null;
    if (!value.isObject() || value.size() > 4) throw invalid("/statements");
    Map<String, Boolean> map = new HashMap<>();
    for (Map.Entry<String, JsonNode> entry : value.properties()) {
      if (entry.getKey().length() > 8 || !entry.getValue().isBoolean())
        throw invalid("/statements");
      map.put(entry.getKey(), entry.getValue().asBoolean());
    }
    return map;
  }

  private static AttemptException invalid(String field) {
    return new AttemptException(AttemptError.ANSWER_INVALID, field);
  }
}
