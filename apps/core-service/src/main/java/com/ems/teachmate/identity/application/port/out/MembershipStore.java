package com.ems.teachmate.identity.application.port.out;

import com.ems.teachmate.identity.domain.model.Membership;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MembershipStore {
  List<Membership> findAllByWorkspaceId(UUID workspaceId);

  Optional<Membership> findByIdAndWorkspaceIdForUpdate(UUID id, UUID workspaceId);

  List<Membership> lockActiveByWorkspaceIdAndRole(UUID workspaceId, String role);

  boolean existsByAccountIdAndWorkspaceIdAndRole(UUID accountId, UUID workspaceId, String role);

  Membership save(Membership membership);

  Membership create(Membership membership);

  List<Membership> findActiveByAccountId(UUID accountId);

  boolean hasActiveRole(UUID accountId, UUID workspaceId, String role);

  java.util.Set<UUID> eligibleClassroomStudents(java.util.Collection<UUID> accountIds);

  java.util.Set<UUID> suspendedAccounts(UUID workspaceId, java.util.Collection<UUID> accountIds);

  boolean hasSuspendedMembership(UUID accountId, UUID workspaceId);

  Membership activate(UUID accountId, UUID workspaceId, String role, java.time.Instant now);
}
