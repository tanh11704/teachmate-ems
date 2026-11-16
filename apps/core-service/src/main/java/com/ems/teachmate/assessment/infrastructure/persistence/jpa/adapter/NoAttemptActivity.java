package com.ems.teachmate.assessment.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.assessment.application.port.out.AttemptActivity;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * AC8 integration is deferred by explicit approval. TM-61 MUST replace this with tenant-scoped
 * attempt data.
 */
@Component
public class NoAttemptActivity implements AttemptActivity {
  public boolean hasAttempts(TenantContext tenant, UUID assessmentId) {
    return false;
  }
}
