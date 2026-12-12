package com.ems.teachmate.attempt.application.port.out;

import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import java.util.UUID;

public interface ProcessingConsent {
  boolean allowed(UUID studentId);

  default void requireAllowed(UUID studentId) {
    if (!allowed(studentId)) throw new AttemptException(AttemptError.GUARDIAN_CONSENT_REQUIRED);
  }
}
