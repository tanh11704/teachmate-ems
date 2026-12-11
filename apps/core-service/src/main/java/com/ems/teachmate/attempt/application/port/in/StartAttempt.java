package com.ems.teachmate.attempt.application.port.in;

import com.ems.teachmate.attempt.application.query.AttemptView;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface StartAttempt {
  Result start(TenantContext tenant, UUID assignmentId);

  record Result(AttemptView view, boolean created) {}
}
