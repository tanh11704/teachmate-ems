package com.ems.teachmate.questionbank.infrastructure.config;

import com.ems.teachmate.questionbank.domain.service.QuestionDifficultyPolicyV1;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class QuestionStatisticsConfiguration {
  @Bean
  QuestionDifficultyPolicyV1 questionDifficultyPolicyV1(
      @Value("${teachmate.question.statistics.min-sample-size:30}") int minSampleSize,
      @Value("${teachmate.question.statistics.hard-upper-bound:0.40}") double hardUpperBound,
      @Value("${teachmate.question.statistics.medium-upper-bound:0.70}") double mediumUpperBound) {
    return new QuestionDifficultyPolicyV1(minSampleSize, hardUpperBound, mediumUpperBound);
  }
}
