package com.ems.teachmate.questionbank.domain.service;

import com.ems.teachmate.questionbank.domain.model.Question;
import java.util.ArrayList;
import java.util.List;

/** Minimum metadata agreed for TM-49: a classified subject and at least one concept. */
public final class QuestionReadinessPolicy {
  public static final String UNCLASSIFIED_SUBJECT = "Chưa phân loại";

  private QuestionReadinessPolicy() {}

  public static List<String> missingFields(Question question) {
    List<String> missing = new ArrayList<>();
    if (question.subject() == null
        || question.subject().isBlank()
        || UNCLASSIFIED_SUBJECT.equalsIgnoreCase(question.subject().trim()))
      missing.add("/subject");
    // Legacy tags still satisfy the gate until the save API accepts concept mappings.
    if (question.concepts().isEmpty() && question.conceptMappings().isEmpty())
      missing.add("/concepts");
    return List.copyOf(missing);
  }
}
