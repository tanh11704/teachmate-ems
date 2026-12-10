package com.ems.teachmate.attempt.application.port.in;

import com.ems.teachmate.attempt.application.query.AttemptView;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface AttemptQueries {
  AttemptView get(TenantContext tenant, UUID attemptId);
}
