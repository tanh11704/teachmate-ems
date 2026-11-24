package com.ems.teachmate.assessment.application.port.out;

import java.util.UUID;

public interface PlanFeatures {
  void requireIncluded(UUID workspaceId);
}
