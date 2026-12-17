package com.ems.teachmate.attempt.presentation.controller;

import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

record RegradeRequest(
    @NotNull(message = "Vui lòng chọn câu hỏi.") UUID questionId,
    JsonNode correctedVersion,
    JsonNode reason) {

  int version() {
    return version(correctedVersion);
  }

  String reasonText() {
    return reason != null && reason.isString() ? reason.asString() : null;
  }

  record Preview(
      @NotNull(message = "Vui lòng chọn câu hỏi.") UUID questionId, JsonNode correctedVersion) {
    int version() {
      return RegradeRequest.version(correctedVersion);
    }
  }

  private static int version(JsonNode node) {
    if (node == null || !node.isIntegralNumber() || !node.canConvertToInt())
      throw new AttemptException(AttemptError.REGRADE_VERSION_INVALID, "/correctedVersion");
    return node.asInt();
  }
}
