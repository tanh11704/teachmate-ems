package com.ems.teachmate.assessment.infrastructure.identity;

import com.ems.teachmate.assessment.application.port.out.LearnerAccess;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.tenancy.domain.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component("studentMembershipAccess")
@RequiredArgsConstructor
public class StudentMembershipAccess implements LearnerAccess {
  private final AccountLookupUseCase accounts;

  @Override
  public boolean isActiveStudent(TenantContext tenant) {
    return accounts.hasActiveRoleAndPermission(
        tenant.accountId(), tenant.tenantId(), "STUDENT", "ASSESSMENT_READ");
  }
}
