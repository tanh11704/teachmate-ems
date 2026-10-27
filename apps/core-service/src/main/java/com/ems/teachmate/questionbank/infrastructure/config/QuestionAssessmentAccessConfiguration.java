package com.ems.teachmate.questionbank.infrastructure.config;

import com.ems.teachmate.questionbank.application.port.out.AssessmentAccessVerifier;
import com.ems.teachmate.questionbank.domain.exception.QuestionAccessDeniedException;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

@AutoConfiguration
public class QuestionAssessmentAccessConfiguration {
  @Bean
  @ConditionalOnMissingBean(AssessmentAccessVerifier.class)
  AssessmentAccessVerifier unavailableAssessmentAccessVerifier() {
    return (tenant, assessmentId, attemptId, permission) -> {
      throw new QuestionAccessDeniedException();
    };
  }
}
