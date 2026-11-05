package com.ems.teachmate.assessment.application.query;

import java.util.*;

public record CatalogQuestion(
    UUID questionId, int version, int latestVersion, Eligibility eligibility, Preview question) {
  public enum Eligibility {
    ELIGIBLE,
    NOT_FOUND,
    NOT_READY,
    LICENSE_REQUIRED,
    VERSION_OUTDATED
  }

  public record Preview(
      String content,
      String type,
      List<Option> options,
      Integer shortAnswerMaxLength,
      String subject,
      String cognitiveLevel,
      int expectedTimeSeconds,
      List<String> concepts) {}

  public record Option(String itemKey, String content) {}
}
