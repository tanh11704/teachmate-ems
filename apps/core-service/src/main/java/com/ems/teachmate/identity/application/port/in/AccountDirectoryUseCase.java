package com.ems.teachmate.identity.application.port.in;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

public interface AccountDirectoryUseCase {
  Map<UUID, StudentIdentity> studentsByIds(TenantContext tenant, Collection<UUID> accountIds);

  Map<String, StudentCandidate> studentsByEmails(
      TenantContext tenant, Collection<String> normalizedEmails);

  // eligible covers account/active student role/effective join permission; suspended is checked
  // separately in the target classroom workspace to report a safe, specific row verdict.
  record StudentCandidate(
      UUID accountId,
      String displayName,
      String maskedEmail,
      String email,
      boolean eligible,
      boolean suspended) {}

  record StudentIdentity(String displayName, String maskedEmail, String email) {}
}
