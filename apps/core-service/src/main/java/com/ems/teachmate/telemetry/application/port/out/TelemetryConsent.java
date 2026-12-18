package com.ems.teachmate.telemetry.application.port.out;

import java.util.UUID;

public interface TelemetryConsent {
  boolean allowed(UUID studentId);
}
