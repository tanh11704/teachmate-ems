package com.ems.teachmate.attempt.infrastructure.config;

import com.ems.teachmate.attempt.application.port.out.AttemptRandom;
import java.security.SecureRandom;
import java.util.random.RandomGenerator;
import org.springframework.stereotype.Component;

@Component
public class SecureAttemptRandom implements AttemptRandom {
  private final SecureRandom random = new SecureRandom();

  @Override
  public RandomGenerator generator() {
    return random;
  }
}
