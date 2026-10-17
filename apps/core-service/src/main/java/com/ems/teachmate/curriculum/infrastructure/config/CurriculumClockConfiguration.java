package com.ems.teachmate.curriculum.infrastructure.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class CurriculumClockConfiguration {
  /** Injected so curriculum services can be tested with a fixed clock. */
  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }
}
