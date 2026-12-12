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

  // Same effective-permission rule as JpaPermissionRepository, batched for CSV imports.
  @org.springframework.data.jpa.repository.Query(
      value =
          """
    SELECT DISTINCT student.account_id FROM identity.memberships student
    WHERE student.account_id IN (:accountIds) AND student.role='STUDENT' AND student.status='ACTIVE'
      AND NOT EXISTS (SELECT 1 FROM identity.account_permission_overrides o
        WHERE o.account_id=student.account_id AND o.workspace_id=student.workspace_id
          AND o.permission_code='CLASSROOM_JOIN' AND o.effect='DENY')
      AND (EXISTS (SELECT 1 FROM identity.memberships m JOIN identity.role_permissions rp ON rp.role=m.role
        WHERE m.account_id=student.account_id AND m.workspace_id=student.workspace_id AND m.status='ACTIVE' AND rp.permission_code='CLASSROOM_JOIN')
        OR EXISTS (SELECT 1 FROM identity.account_permission_overrides o
          WHERE o.account_id=student.account_id AND o.workspace_id=student.workspace_id
            AND o.permission_code='CLASSROOM_JOIN' AND o.effect='GRANT'))
    """,
      nativeQuery = true)
  java.util.Set<UUID> eligibleClassroomStudents(java.util.Collection<UUID> accountIds);

  @org.springframework.data.jpa.repository.Query(
      "select distinct m.accountId from MembershipEntity m where m.workspaceId=:workspaceId and m.accountId in :accountIds and m.status=com.ems.teachmate.identity.domain.model.MembershipStatus.SUSPENDED")
  java.util.Set<UUID> suspendedAccounts(UUID workspaceId, java.util.Collection<UUID> accountIds);

  boolean existsByAccountIdAndWorkspaceIdAndStatus(
      UUID accountId, UUID workspaceId, MembershipStatus status);

  @org.springframework.data.jpa.repository.Query(
      "select distinct m.accountId from MembershipEntity m where m.workspaceId=:workspaceId and m.status=:status")
  java.util.Set<UUID> findAccountIdsByWorkspaceAndStatus(UUID workspaceId, MembershipStatus status);

  @org.springframework.data.jpa.repository.Query(
      """
      SELECT COUNT(m) > 0 FROM MembershipEntity m JOIN WorkspaceEntity w ON w.id = m.workspaceId
      WHERE m.accountId = :accountId AND m.workspaceId = :workspaceId
        AND m.role = :role AND m.status = :status AND w.status = ACTIVE
      """)
  boolean existsByAccountIdAndWorkspaceIdAndRoleAndStatus(
      UUID accountId, UUID workspaceId, String role, MembershipStatus status);

  Optional<MembershipEntity> findByAccountIdAndWorkspaceIdAndRole(
      UUID accountId, UUID workspaceId, String role);
}
