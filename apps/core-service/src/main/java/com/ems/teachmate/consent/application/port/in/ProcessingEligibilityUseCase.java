package com.ems.teachmate.consent.application.port.in;

import com.ems.teachmate.consent.domain.model.EligibilityDecision;
import com.ems.teachmate.consent.domain.model.ProcessingPurpose;
import java.time.Instant;
import java.util.UUID;

public interface ProcessingEligibilityUseCase {
  EligibilityDecision evaluate(UUID studentId, ProcessingPurpose purpose, Instant now);

  boolean isEnforcementActive();

  /**
   * Checks inside the caller's processing transaction, synchronized with changes to student
   * consent.
   */
  boolean eligibleForProcessing(UUID studentId, ProcessingPurpose purpose);
}
