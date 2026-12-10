package com.ems.teachmate.identity.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.PermissionEntity;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface JpaPermissionRepository extends JpaRepository<PermissionEntity, String> {
  interface EffectivePermission {
    UUID getWorkspaceId();

    String getPermissionCode();
  }

  @Query(
      value =
          """
          WITH active_memberships AS (
            SELECT m.workspace_id, m.role FROM identity.memberships m
            JOIN organization.workspaces w ON w.id = m.workspace_id AND w.status = 'ACTIVE'
            WHERE m.account_id = :accountId AND m.status = 'ACTIVE'
          ), effective AS (
            SELECT m.workspace_id, rp.permission_code
            FROM active_memberships m JOIN identity.role_permissions rp ON rp.role = m.role
            WHERE NOT EXISTS (
              SELECT 1 FROM identity.account_permission_overrides o
              WHERE o.account_id = :accountId AND o.workspace_id = m.workspace_id
                AND o.permission_code = rp.permission_code AND o.effect = 'DENY'
            )
            UNION
            SELECT o.workspace_id, o.permission_code
            FROM identity.account_permission_overrides o
            WHERE o.account_id = :accountId AND o.effect = 'GRANT'
              AND EXISTS (SELECT 1 FROM active_memberships m WHERE m.workspace_id = o.workspace_id)
          )
          SELECT workspace_id AS workspaceId, permission_code AS permissionCode
          FROM effective ORDER BY workspace_id, permission_code
          """,
      nativeQuery = true)
  List<EffectivePermission> findEffectiveByAccountId(UUID accountId);

  @Query(
      value =
          """
          SELECT EXISTS (
            SELECT 1
            FROM identity.memberships m
            JOIN organization.workspaces w ON w.id = m.workspace_id AND w.status = 'ACTIVE'
            JOIN identity.role_permissions rp
              ON rp.role = m.role AND rp.permission_code = :permissionCode
            WHERE m.account_id = :accountId AND m.workspace_id = :workspaceId
              AND m.status = 'ACTIVE'
              AND NOT EXISTS (
                SELECT 1 FROM identity.account_permission_overrides o
                WHERE o.account_id = :accountId AND o.workspace_id = :workspaceId
                  AND o.permission_code = :permissionCode AND o.effect = 'DENY'
              )
            UNION ALL
            SELECT 1
            FROM identity.account_permission_overrides o
            WHERE o.account_id = :accountId AND o.workspace_id = :workspaceId
              AND o.permission_code = :permissionCode AND o.effect = 'GRANT'
              AND EXISTS (
                SELECT 1 FROM identity.memberships m
                JOIN organization.workspaces w ON w.id = m.workspace_id AND w.status = 'ACTIVE'
                WHERE m.account_id = :accountId AND m.workspace_id = :workspaceId
                  AND m.status = 'ACTIVE'
              )
          )
          """,
      nativeQuery = true)
  boolean existsEffective(UUID accountId, UUID workspaceId, String permissionCode);

  @Query(
      value =
          """
          SELECT DISTINCT m.account_id
          FROM identity.memberships m
          JOIN identity.accounts a ON a.id = m.account_id AND a.status = 'ACTIVE'
          JOIN organization.workspaces w ON w.id = m.workspace_id AND w.status = 'ACTIVE'
          LEFT JOIN identity.account_permission_overrides o
            ON o.account_id = m.account_id AND o.workspace_id = m.workspace_id
              AND o.permission_code = :permissionCode
          WHERE m.workspace_id = :workspaceId AND m.status = 'ACTIVE'
            AND (o.effect = 'GRANT' OR (o.effect IS NULL AND EXISTS (
              SELECT 1 FROM identity.role_permissions rp
              WHERE rp.role = m.role AND rp.permission_code = :permissionCode
            )))
          """,
      nativeQuery = true)
  List<UUID> findActiveAccountsWithPermission(UUID workspaceId, String permissionCode);

  @Query(
      value =
          """
          SELECT EXISTS (
            SELECT 1 FROM identity.memberships m
            JOIN identity.accounts a ON a.id = m.account_id AND a.status = 'ACTIVE'
            JOIN organization.workspaces w
              ON w.id = m.workspace_id AND w.type = 'PLATFORM' AND w.status = 'ACTIVE'
            WHERE m.account_id = :accountId AND m.status = 'ACTIVE' AND m.role = 'SYSTEM_ADMIN'
              AND NOT EXISTS (
                SELECT 1 FROM identity.account_permission_overrides o
                WHERE o.account_id = m.account_id AND o.workspace_id = m.workspace_id
                  AND o.permission_code = :permissionCode AND o.effect = 'DENY'
              )
              AND (
                EXISTS (SELECT 1 FROM identity.role_permissions rp
                        WHERE rp.role = m.role AND rp.permission_code = :permissionCode)
                OR EXISTS (
                  SELECT 1 FROM identity.account_permission_overrides o
                  WHERE o.account_id = m.account_id AND o.workspace_id = m.workspace_id
                    AND o.permission_code = :permissionCode AND o.effect = 'GRANT'
                )
              )
          )
          """,
      nativeQuery = true)
  boolean existsPlatformPermission(UUID accountId, String permissionCode);
}
