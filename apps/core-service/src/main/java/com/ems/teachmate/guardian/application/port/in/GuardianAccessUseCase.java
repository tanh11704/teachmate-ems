package com.ems.teachmate.guardian.application.port.in;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Optional;
import java.util.UUID;

public interface GuardianAccessUseCase {
  boolean canReadStudent(TenantContext parentTenant, UUID studentId);

  Optional<UUID> activeLinkId(UUID parentId, UUID studentId);
}
