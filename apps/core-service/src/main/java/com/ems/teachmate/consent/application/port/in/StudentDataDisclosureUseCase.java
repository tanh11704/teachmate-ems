package com.ems.teachmate.consent.application.port.in;

import com.ems.teachmate.consent.domain.model.ProcessingPurpose;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface StudentDataDisclosureUseCase {
  /**
   * Always checks current guardian access. When enforcement is active, also requires eligibility
   * for disclosure to this guardian and for any additional requested purpose. For decisions
   * independent of activation, use {@link ProcessingEligibilityUseCase}.
   */
  boolean canDisclose(TenantContext parent, UUID studentId, ProcessingPurpose purpose);
}
