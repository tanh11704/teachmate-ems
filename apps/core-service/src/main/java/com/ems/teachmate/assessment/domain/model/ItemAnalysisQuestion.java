package com.ems.teachmate.assessment.domain.model;

import java.util.List;
import java.util.UUID;

/** Pinned content available to the report, without any grading key. */
public record ItemAnalysisQuestion(
    UUID questionId, int questionVersion, String content, Kind kind, List<Option> options) {
  public ItemAnalysisQuestion {
    options = List.copyOf(options);
  }

  public enum Kind {
    MULTIPLE_CHOICE,
    TRUE_FALSE,
    SHORT_ANSWER,
    ESSAY
  }

  public record Option(String optionId, String content) {}
}
