package com.ems.teachmate.attempt.infrastructure.identity;

import com.ems.teachmate.attempt.application.port.out.TakerAccess;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.tenancy.domain.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component("attemptTakerAccess")
@RequiredArgsConstructor
public class StudentTakerAccess implements TakerAccess {
  private final AccountLookupUseCase accounts;

  @Override
  public boolean canTake(TenantContext tenant) {
    return accounts.hasActiveRoleAndPermission(
        tenant.accountId(), tenant.tenantId(), "STUDENT", "ASSESSMENT_TAKE");
  }
}
