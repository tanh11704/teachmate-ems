package com.ems.teachmate.identity.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.identity.domain.model.MembershipStatus;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.MembershipEntity;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface JpaMembershipRepository extends JpaRepository<MembershipEntity, UUID> {
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  List<MembershipEntity> findWithLockByAccountIdAndWorkspaceIdAndStatusOrderById(
      UUID accountId, UUID workspaceId, MembershipStatus status);

  List<MembershipEntity> findByWorkspaceIdOrderByCreatedAt(UUID workspaceId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<MembershipEntity> findWithLockByIdAndWorkspaceId(UUID id, UUID workspaceId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  List<MembershipEntity> findWithLockByWorkspaceIdAndRoleAndStatusOrderById(
      UUID workspaceId, String role, MembershipStatus status);

  boolean existsByAccountIdAndWorkspaceIdAndRole(UUID accountId, UUID workspaceId, String role);

  List<MembershipEntity> findByAccountIdAndStatus(UUID accountId, MembershipStatus status);

  List<MembershipEntity> findByAccountIdInAndStatus(List<UUID> accountIds, MembershipStatus status);

  boolean existsByAccountIdAndWorkspaceIdAndStatus(
      UUID accountId, UUID workspaceId, MembershipStatus status);

  boolean existsByAccountIdAndWorkspaceIdAndRoleAndStatus(
      UUID accountId, UUID workspaceId, String role, MembershipStatus status);

  Optional<MembershipEntity> findByAccountIdAndWorkspaceIdAndRole(
      UUID accountId, UUID workspaceId, String role);
}
