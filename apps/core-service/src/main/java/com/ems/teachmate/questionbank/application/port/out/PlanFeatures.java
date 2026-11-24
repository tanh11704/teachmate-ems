package com.ems.teachmate.questionbank.application.port.out;

import java.util.UUID;

public interface PlanFeatures {
  void requireIncluded(UUID workspaceId);
}
