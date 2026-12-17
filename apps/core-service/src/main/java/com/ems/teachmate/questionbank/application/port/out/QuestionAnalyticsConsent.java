package com.ems.teachmate.questionbank.application.port.out;

import java.util.UUID;

public interface QuestionAnalyticsConsent {
  boolean enforcementActive();

  boolean eligible(UUID workspaceId, UUID attemptId);
}
