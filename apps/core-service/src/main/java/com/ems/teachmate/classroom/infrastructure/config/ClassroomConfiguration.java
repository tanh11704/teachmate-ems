package com.ems.teachmate.classroom.infrastructure.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ClassroomConfiguration {
  @Bean
  public Clock classroomClock() {
    return Clock.systemUTC();
  }
}
