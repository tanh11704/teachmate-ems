package com.ems.teachmate.guardian.application.service;

import com.ems.teachmate.guardian.application.port.in.GuardianAccessUseCase;
import com.ems.teachmate.guardian.application.port.out.GuardianLinkStore;
import com.ems.teachmate.guardian.domain.model.GuardianLink;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GuardianAccessService implements GuardianAccessUseCase {
  private final AccountLookupUseCase accounts;
  private final GuardianLinkStore links;

  public boolean canReadStudent(TenantContext tenant, UUID studentId) {
    return accounts.hasActiveRoleAndPermission(
            tenant.accountId(), tenant.tenantId(), "PARENT", "CHILD_PROGRESS_READ")
        && activeLinkId(tenant.accountId(), studentId).isPresent()
        && accounts.activeAccount(studentId).isPresent();
  }

  @Override
  public Optional<UUID> activeLinkId(UUID parentId, UUID studentId) {
    return links.findActiveByParentAndStudent(parentId, studentId).map(GuardianLink::id);
  }
}
