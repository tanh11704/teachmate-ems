package com.ems.teachmate.consent.application.service;

import com.ems.teachmate.consent.application.port.in.StudentDataDisclosureUseCase;
import com.ems.teachmate.consent.domain.model.ProcessingPurpose;
import com.ems.teachmate.guardian.application.port.in.GuardianAccessUseCase;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class StudentDataDisclosureService implements StudentDataDisclosureUseCase {
  private final GuardianAccessUseCase links;
  private final ProcessingEligibilityService eligibility;
  private final Clock clock;

  public boolean canDisclose(TenantContext parent, UUID studentId, ProcessingPurpose purpose) {
    if (purpose == null || !links.canReadStudent(parent, studentId)) return false;
    if (!eligibility.isEnforcementActive()) return true;
    Instant now = clock.instant();
    return eligibility.evaluateDisclosure(studentId, parent.accountId(), now).eligible()
        && (purpose == ProcessingPurpose.GUARDIAN_DISCLOSURE
            || eligibility.evaluate(studentId, purpose, now).eligible());
  }
}
