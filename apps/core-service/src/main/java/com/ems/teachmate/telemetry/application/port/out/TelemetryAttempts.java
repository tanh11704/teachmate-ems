package com.ems.teachmate.telemetry.application.port.out;

import com.ems.teachmate.attempt.application.port.in.AttemptTelemetryAccess.TelemetryAttempt;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Optional;
import java.util.UUID;

public interface TelemetryAttempts {
  Optional<TelemetryAttempt> findOwned(TenantContext tenant, UUID attemptId);
}
