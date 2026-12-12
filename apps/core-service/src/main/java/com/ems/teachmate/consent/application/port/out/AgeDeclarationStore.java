package com.ems.teachmate.consent.application.port.out;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface AgeDeclarationStore {
  Optional<String> latest(UUID studentId, UUID policyId, Instant asOf);

  void append(UUID studentId, UUID policyId, String ageGroupCode, Instant now);
}
