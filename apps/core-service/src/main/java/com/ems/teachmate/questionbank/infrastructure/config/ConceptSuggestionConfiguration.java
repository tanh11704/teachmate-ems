package com.ems.teachmate.questionbank.infrastructure.config;

import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.questionbank.application.port.out.ConceptCatalog;
import com.ems.teachmate.questionbank.application.port.out.ConceptSuggester;
import com.ems.teachmate.questionbank.application.port.out.ConceptSuggestionStore;
import com.ems.teachmate.questionbank.application.port.out.QuestionImportStore;
import com.ems.teachmate.questionbank.application.service.ConceptSuggestionService;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(ConceptSuggestionProperties.class)
class ConceptSuggestionConfiguration {
  @Bean
  ConceptSuggestionService conceptSuggestionService(
      RbacStore rbac,
      QuestionImportStore imports,
      ConceptSuggestionStore suggestions,
      ConceptCatalog catalog,
      ConceptSuggester suggester,
      ConceptSuggestionProperties properties) {
    return new ConceptSuggestionService(
        rbac,
        imports,
        suggestions,
        catalog,
        suggester,
        properties.highConfidenceThreshold(),
        properties.maxPerCandidate());
  }
}
