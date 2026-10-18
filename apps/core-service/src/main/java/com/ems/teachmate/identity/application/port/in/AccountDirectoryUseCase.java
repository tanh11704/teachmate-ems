package com.ems.teachmate.identity.application.port.in;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

public interface AccountDirectoryUseCase {
  Map<UUID, StudentIdentity> studentsByIds(TenantContext tenant, Collection<UUID> accountIds);

  record StudentIdentity(String displayName, String maskedEmail, String email) {}
}
