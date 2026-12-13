package com.ems.teachmate.attempt.presentation.controller;

import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import tools.jackson.databind.JsonNode;

@JsonIgnoreProperties(ignoreUnknown = true)
record QuestionFeedbackRequest(JsonNode category, JsonNode comment) {
  String categoryText() {
    return text(category);
  }

  String commentText() {
    return text(comment);
  }

  record Dismissal(JsonNode note) {
    String noteText() {
      if (note != null && !note.isNull() && !note.isString())
        throw new AttemptException(AttemptError.QUESTION_FEEDBACK_INVALID, "/note");
      return text(note);
    }
  }

  private static String text(JsonNode value) {
    return value != null && value.isString() ? value.asString() : null;
  }
}
