package com.ems.teachmate.questionbank.application.port.out;

import java.util.List;
import java.util.UUID;

public interface ConceptSuggester {
  String modelVersion();

  List<ScoredConcept> suggest(String questionContent, List<ConceptOption> catalog);

  record ScoredConcept(UUID conceptId, double confidence) {}

  record ConceptOption(
      UUID conceptId, String name, String chapterName, String lessonName, boolean platform) {}
}
