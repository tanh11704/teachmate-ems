package com.ems.teachmate.assessment.application.port.out;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

/** Authoritative tenant-scoped activity used to freeze publication feedback settings. */
public interface AttemptActivity {
  boolean hasAttempts(TenantContext tenant, UUID assessmentId);
}
