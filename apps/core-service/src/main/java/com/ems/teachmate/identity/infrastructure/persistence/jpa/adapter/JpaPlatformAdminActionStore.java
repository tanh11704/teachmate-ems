package com.ems.teachmate.identity.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.identity.application.port.out.PlatformAdminActionStore;
import com.ems.teachmate.identity.application.query.*;
import com.ems.teachmate.identity.domain.model.*;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.mapper.PlatformAdminActionMapper;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.repository.JpaPlatformAdminActionRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaPlatformAdminActionStore implements PlatformAdminActionStore {
  private final JpaPlatformAdminActionRepository repository;
  private final PlatformAdminActionMapper mapper;
  private final NamedParameterJdbcTemplate jdbc;
  private static final String ACTION_VIEW =
      """
      SELECT x.*,a.email AS actor_email,t.email AS target_email,w.name AS workspace_name
      FROM identity.platform_admin_actions x JOIN identity.accounts a ON a.id=x.actor_account_id
      LEFT JOIN identity.accounts t ON t.id=x.target_account_id LEFT JOIN organization.workspaces w ON w.id=x.target_workspace_id
      """;

  public PlatformAdminActionView append(PlatformAdminAction action) {
    repository.saveAndFlush(mapper.toEntity(action));
    return jdbc.query(ACTION_VIEW + " WHERE x.id=:id", Map.of("id", action.id()), this::view)
        .getFirst();
  }

  public PlatformAdminActionView latestFor(UUID accountId, UUID workspaceId) {
    List<PlatformAdminActionView> rows = find(accountId, workspaceId, 1, null).items();
    return rows.isEmpty() ? null : rows.getFirst();
  }

  public PlatformAdminActionPage find(
      UUID accountId, UUID workspaceId, int limit, PlatformAdminActionCursor cursor) {
    MapSqlParameterSource p = new MapSqlParameterSource("limit", limit + 1);
    String filter = "";
    if (accountId != null) {
      filter += " AND x.target_account_id=:account";
      p.addValue("account", accountId);
    }
    if (workspaceId != null) {
      filter += " AND x.target_workspace_id=:workspace";
      p.addValue("workspace", workspaceId);
    }
    if (cursor != null) {
      filter += " AND (x.occurred_at,x.id)<(:time,:id)";
      p.addValue("time", java.sql.Timestamp.from(cursor.occurredAt())).addValue("id", cursor.id());
    }
    List<PlatformAdminActionView> rows =
        jdbc.query(
            ACTION_VIEW
                + " WHERE true"
                + filter
                + " ORDER BY x.occurred_at DESC,x.id DESC LIMIT :limit",
            p,
            this::view);
    List<PlatformAdminActionView> items = rows.stream().limit(limit).toList();
    PlatformAdminActionView last = items.isEmpty() ? null : items.getLast();
    return new PlatformAdminActionPage(
        items,
        rows.size() > limit ? new PlatformAdminActionCursor(last.occurredAt(), last.id()) : null);
  }

  private PlatformAdminActionView view(ResultSet r, int row) throws SQLException {
    return new PlatformAdminActionView(
        r.getObject("id", UUID.class),
        PlatformAdminActionType.valueOf(r.getString("action_type")),
        new PlatformAdminActionView.Actor(
            r.getObject("actor_account_id", UUID.class), r.getString("actor_email")),
        r.getObject("target_account_id", UUID.class),
        r.getString("target_email"),
        r.getObject("target_workspace_id", UUID.class),
        r.getString("workspace_name"),
        r.getString("previous_status"),
        r.getString("new_status"),
        r.getString("reason"),
        r.getTimestamp("occurred_at").toInstant());
  }
}
