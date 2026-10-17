package com.ems.teachmate.assessment.infrastructure.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AssessmentConfiguration {
  @Bean("assessmentClock")
  Clock assessmentClock() {
    return Clock.systemUTC();
  }
}
