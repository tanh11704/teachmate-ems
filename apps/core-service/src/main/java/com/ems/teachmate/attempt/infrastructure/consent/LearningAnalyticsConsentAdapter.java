package com.ems.teachmate.attempt.infrastructure.consent;

import com.ems.teachmate.attempt.application.port.out.LearningAnalyticsConsent;
import com.ems.teachmate.consent.application.port.in.ProcessingEligibilityUseCase;
import com.ems.teachmate.consent.domain.model.ProcessingPurpose;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class LearningAnalyticsConsentAdapter implements LearningAnalyticsConsent {
  private final ProcessingEligibilityUseCase eligibility;

  @Override
  public boolean enforcementActive() {
    return eligibility.isEnforcementActive();
  }

  @Override
  public boolean allowed(UUID studentId) {
    return eligibility.eligibleForProcessing(studentId, ProcessingPurpose.LEARNING_ANALYTICS);
  }
}
