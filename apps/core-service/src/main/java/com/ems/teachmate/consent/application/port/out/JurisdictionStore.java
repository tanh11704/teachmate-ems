package com.ems.teachmate.consent.application.port.out;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface JurisdictionStore {
  Optional<String> verifiedJurisdiction(UUID studentId, Instant now);
}
