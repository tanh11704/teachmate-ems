package com.ems.teachmate.questionbank.infrastructure.config;

import com.ems.teachmate.questionbank.domain.model.Question;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("teachmate.question.import.concept-suggestion")
public record ConceptSuggestionProperties(
    @DefaultValue("0.9") double highConfidenceThreshold, @DefaultValue("3") int maxPerCandidate) {
  public ConceptSuggestionProperties {
    if (!(highConfidenceThreshold >= 0 && highConfidenceThreshold <= 1)
        || maxPerCandidate < 1
        || maxPerCandidate > Question.MAX_CONCEPT_MAPPINGS) {
      throw new IllegalArgumentException("Cấu hình gợi ý khái niệm không hợp lệ.");
    }
  }
}
