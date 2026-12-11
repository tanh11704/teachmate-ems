package com.ems.teachmate.identity.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.identity.application.port.out.*;
import com.ems.teachmate.identity.application.query.*;
import com.ems.teachmate.identity.domain.model.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaPlatformAdminStore implements PlatformAdminStore {
  private final NamedParameterJdbcTemplate jdbc;
  private final RbacStore rbac;
  private static final String ACCOUNT =
      """
      SELECT a.id,a.email,a.display_name,a.status,a.created_at,
      (SELECT count(DISTINCT m.workspace_id) FROM identity.memberships m JOIN organization.workspaces w ON w.id=m.workspace_id AND w.status='ACTIVE'
      WHERE m.account_id=a.id AND m.status='ACTIVE') AS active_count FROM identity.accounts a
      """;
  private static final String TENANT =
      """
      SELECT w.id,w.name,w.slug,w.type,w.status,w.created_at,
      (SELECT count(DISTINCT m.account_id) FROM identity.memberships m JOIN identity.accounts a ON a.id=m.account_id AND a.status='ACTIVE'
      WHERE m.workspace_id=w.id AND m.status='ACTIVE') AS active_count FROM organization.workspaces w
      """;

  private AdminAccountSummary account(ResultSet r, int row) throws SQLException {
    return new AdminAccountSummary(
        r.getObject("id", UUID.class),
        r.getString("email"),
        r.getString("display_name"),
        AccountStatus.valueOf(r.getString("status")),
        r.getTimestamp("created_at").toInstant(),
        r.getLong("active_count"));
  }

  private AdminTenantSummary tenant(ResultSet r, int row) throws SQLException {
    return new AdminTenantSummary(
        r.getObject("id", UUID.class),
        r.getString("name"),
        r.getString("slug"),
        WorkspaceType.valueOf(r.getString("type")),
        WorkspaceStatus.valueOf(r.getString("status")),
        r.getLong("active_count"),
        r.getTimestamp("created_at").toInstant());
  }

  private String pattern(String q) {
    return "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
  }

  public List<AdminAccountSummary> searchAccounts(String q, AccountStatus status, int limit) {
    MapSqlParameterSource p = new MapSqlParameterSource("q", pattern(q)).addValue("limit", limit);
    String filter = status == null ? "" : " AND a.status=:status";
    if (status != null) p.addValue("status", status.name());
    return jdbc.query(
        ACCOUNT
            + " WHERE (a.email ILIKE :q ESCAPE '\\' OR a.display_name ILIKE :q ESCAPE '\\')"
            + filter
            + " ORDER BY a.email,a.id LIMIT :limit",
        p,
        this::account);
  }

  public List<AdminTenantSummary> searchTenants(
      String q, WorkspaceType type, WorkspaceStatus status, int limit) {
    MapSqlParameterSource p = new MapSqlParameterSource("q", pattern(q)).addValue("limit", limit);
    String filter = "";
    if (type != null) {
      filter += " AND w.type=:type";
      p.addValue("type", type.name());
    }
    if (status != null) {
      filter += " AND w.status=:status";
      p.addValue("status", status.name());
    }
    return jdbc.query(
        TENANT
            + " WHERE (w.name ILIKE :q ESCAPE '\\' OR w.slug ILIKE :q ESCAPE '\\')"
            + filter
            + " ORDER BY w.name,w.id LIMIT :limit",
        p,
        this::tenant);
  }

  public Optional<AdminAccountSummary> findAccountForUpdate(UUID id) {
    return jdbc
        .query(ACCOUNT + " WHERE a.id=:id FOR UPDATE OF a", Map.of("id", id), this::account)
        .stream()
        .findFirst();
  }

  public Optional<AdminTenantSummary> findTenantForUpdate(UUID id) {
    return jdbc
        .query(TENANT + " WHERE w.id=:id FOR UPDATE OF w", Map.of("id", id), this::tenant)
        .stream()
        .findFirst();
  }

  public Optional<UUID> currentLockAction(UUID id) {
    return Optional.ofNullable(
        jdbc.queryForObject(
            "SELECT current_lock_action_id FROM identity.accounts WHERE id=:id",
            Map.of("id", id),
            UUID.class));
  }

  public void saveAccountStatus(UUID id, AccountStatus status, Instant now, UUID lockActionId) {
    jdbc.update(
        "UPDATE identity.accounts SET status=:status, updated_at=:now, current_lock_action_id=:action WHERE id=:id",
        new MapSqlParameterSource("id", id)
            .addValue("status", status.name())
            .addValue("now", java.sql.Timestamp.from(now))
            .addValue("action", lockActionId));
  }

  public boolean clearAvatar(UUID id, Instant now) {
    return jdbc.update(
            "UPDATE identity.accounts SET avatar_media_id=NULL, updated_at=:now WHERE id=:id",
            Map.of("id", id, "now", java.sql.Timestamp.from(now)))
        == 1;
  }

  public void saveTenantStatus(UUID id, WorkspaceStatus status) {
    jdbc.update(
        "UPDATE organization.workspaces SET status=:status WHERE id=:id",
        Map.of("id", id, "status", status.name()));
  }

  public Optional<AccountScopeView> accountScope(UUID id) {
    List<AdminAccountSummary> rows =
        jdbc.query(ACCOUNT + " WHERE a.id=:id", Map.of("id", id), this::account);
    if (rows.isEmpty()) return Optional.empty();
    List<AccountScopeView.Membership> memberships =
        jdbc.query(
            """
            SELECT w.id,w.name,w.type,w.status AS workspace_status,m.role,m.status FROM identity.memberships m
            JOIN organization.workspaces w ON w.id=m.workspace_id WHERE m.account_id=:id ORDER BY w.name,m.role,m.id
            """,
            Map.of("id", id),
            (r, n) ->
                new AccountScopeView.Membership(
                    r.getObject("id", UUID.class),
                    r.getString("name"),
                    WorkspaceType.valueOf(r.getString("type")),
                    WorkspaceStatus.valueOf(r.getString("workspace_status")),
                    r.getString("role"),
                    MembershipStatus.valueOf(r.getString("status"))));
    return Optional.of(
        new AccountScopeView(
            rows.getFirst(),
            rbac.hasPlatformPermission(id, "SYSTEM_MANAGE"),
            memberships,
            rbac.findEffectiveByAccountId(id),
            null));
  }

  public Optional<TenantScopeView> tenantScope(UUID id) {
    List<AdminTenantSummary> rows =
        jdbc.query(TENANT + " WHERE w.id=:id", Map.of("id", id), this::tenant);
    if (rows.isEmpty()) return Optional.empty();
    Map<String, Long> roles = counts(id, "role");
    Map<String, Long> statuses = counts(id, "status");
    List<TenantScopeView.Owner> owners =
        rows.getFirst().type() != WorkspaceType.ORGANIZATION
            ? List.of()
            : jdbc.query(
                """
                SELECT DISTINCT a.email,a.display_name FROM identity.memberships m JOIN identity.accounts a ON a.id=m.account_id
                WHERE m.workspace_id=:id AND m.role='ORG_OWNER' AND m.status='ACTIVE' ORDER BY a.email
                """,
                Map.of("id", id),
                (r, n) -> new TenantScopeView.Owner(r.getString(1), r.getString(2)));
    return Optional.of(new TenantScopeView(rows.getFirst(), roles, statuses, owners, null));
  }

  private Map<String, Long> counts(UUID id, String column) {
    Map<String, Long> result = new LinkedHashMap<>();
    jdbc.query(
        "SELECT "
            + column
            + ",count(DISTINCT account_id) FROM identity.memberships WHERE workspace_id=:id GROUP BY "
            + column
            + " ORDER BY "
            + column,
        Map.of("id", id),
        (org.springframework.jdbc.core.RowCallbackHandler)
            r -> result.put(r.getString(1), r.getLong(2)));
    return result;
  }

  @Override
  public Map<UUID, String> accountEmails(Collection<UUID> ids) {
    Map<UUID, String> emails = new HashMap<>();
    jdbc.query(
        "SELECT id, email FROM identity.accounts WHERE id IN (:ids)",
        Map.of("ids", ids),
        row -> {
          emails.put(row.getObject("id", UUID.class), row.getString("email"));
        });
    return emails;
  }
}
