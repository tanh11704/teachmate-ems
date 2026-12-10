package com.ems.teachmate.attempt.application.port.out;

import com.ems.teachmate.tenancy.domain.TenantContext;

public interface TakerAccess {
  boolean canTake(TenantContext tenant);
}
