package com.ems.teachmate.attempt.infrastructure.consent;

import com.ems.teachmate.attempt.application.port.out.ProcessingConsent;
import com.ems.teachmate.consent.application.port.in.ProcessingEligibilityUseCase;
import com.ems.teachmate.consent.domain.model.ProcessingPurpose;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class ConsentProcessingAdapter implements ProcessingConsent {
  private final ProcessingEligibilityUseCase eligibility;

  public boolean allowed(UUID studentId) {
    return !eligibility.isEnforcementActive()
        || eligibility.eligibleForProcessing(studentId, ProcessingPurpose.CORE_ASSESSMENT);
  }
}
