package com.ems.teachmate.questionbank.application.query;

import java.util.List;
import java.util.UUID;

public record PublishedQuestionConcepts(
    UUID questionId, int version, List<QuestionRevisionConcept> concepts) {
  public PublishedQuestionConcepts {
    concepts = List.copyOf(concepts);
  }
}
