package com.ems.teachmate.assessment.application.port.out;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

/** TM-61 must implement this using authoritative tenant-scoped attempt data. */
public interface AttemptActivity {
  boolean hasAttempts(TenantContext tenant, UUID assessmentId);
}
