package com.ems.teachmate.assessment.infrastructure.config;

import com.ems.teachmate.assessment.application.port.out.SeedSource;
import java.security.SecureRandom;
import org.springframework.stereotype.Component;

@Component
class SecureRandomSeedSource implements SeedSource {
  private final SecureRandom random = new SecureRandom();

  public long next() {
    return random.nextLong(0, 9007199254740992L);
  }
}
