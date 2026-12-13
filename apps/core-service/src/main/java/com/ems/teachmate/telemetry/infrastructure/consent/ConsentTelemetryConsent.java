package com.ems.teachmate.telemetry.infrastructure.consent;

import com.ems.teachmate.consent.application.port.in.ProcessingEligibilityUseCase;
import com.ems.teachmate.consent.domain.model.ProcessingPurpose;
import com.ems.teachmate.telemetry.application.port.out.TelemetryConsent;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class ConsentTelemetryConsent implements TelemetryConsent {
  private static final ProcessingPurpose TELEMETRY_PURPOSE = ProcessingPurpose.LEARNING_ANALYTICS;
  private final ProcessingEligibilityUseCase eligibility;

  @Override
  public boolean allowed(UUID studentId) {
    return !eligibility.isEnforcementActive()
        || eligibility.eligibleForProcessing(studentId, TELEMETRY_PURPOSE);
  }
}
