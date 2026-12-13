package com.ems.teachmate.attempt.application.port.out;

import java.util.UUID;

public interface LearningAnalyticsConsent {
  boolean enforcementActive();

  boolean allowed(UUID studentId);
}
