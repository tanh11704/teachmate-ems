package com.ems.teachmate.telemetry.infrastructure.attempt;

import com.ems.teachmate.attempt.application.port.in.AttemptTelemetryAccess;
import com.ems.teachmate.attempt.application.port.in.AttemptTelemetryAccess.TelemetryAttempt;
import com.ems.teachmate.telemetry.application.port.out.TelemetryAttempts;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class AttemptTelemetryAttempts implements TelemetryAttempts {
  private final AttemptTelemetryAccess attempts;

  @Override
  public Optional<TelemetryAttempt> findOwned(TenantContext tenant, UUID attemptId) {
    return attempts.findOwned(tenant, attemptId);
  }
}
