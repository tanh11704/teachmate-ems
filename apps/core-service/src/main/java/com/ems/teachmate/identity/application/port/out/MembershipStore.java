package com.ems.teachmate.identity.application.port.out;

import com.ems.teachmate.identity.domain.model.Membership;
import java.util.List;
import java.util.UUID;

public interface MembershipStore {
  Membership create(Membership membership);

  List<Membership> findActiveByAccountId(UUID accountId);

  boolean hasActiveRole(UUID accountId, UUID workspaceId, String role);

  boolean hasSuspendedMembership(UUID accountId, UUID workspaceId);

  Membership activate(UUID accountId, UUID workspaceId, String role, java.time.Instant now);
}
