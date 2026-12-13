package com.ems.teachmate.analytics.application.port.out;

import com.ems.teachmate.analytics.domain.model.MaturityPolicy;

public interface MaturityPolicySource {
  MaturityPolicy current();
}
