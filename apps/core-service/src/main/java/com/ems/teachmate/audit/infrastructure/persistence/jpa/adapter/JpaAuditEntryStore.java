package com.ems.teachmate.audit.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.audit.application.port.out.AuditEntryStore;
import com.ems.teachmate.audit.application.query.AuditTimelineCursor;
import com.ems.teachmate.audit.application.query.AuditTrailFilter;
import com.ems.teachmate.audit.application.query.AuditTrailRecord;
import com.ems.teachmate.audit.domain.model.AuditEntry;
import com.ems.teachmate.audit.domain.model.AuditSource;
import com.ems.teachmate.audit.infrastructure.persistence.jpa.mapper.AuditEntryPersistenceMapper;
import com.ems.teachmate.audit.infrastructure.persistence.jpa.repository.JpaAuditEntryRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Repository
public class JpaAuditEntryStore implements AuditEntryStore {
  private final JpaAuditEntryRepository repository;
  private final AuditEntryPersistenceMapper mapper;
  private final ObjectMapper json;
  private final NamedParameterJdbcTemplate jdbc;

  public JpaAuditEntryStore(
      JpaAuditEntryRepository repository,
      AuditEntryPersistenceMapper mapper,
      ObjectMapper json,
      NamedParameterJdbcTemplate jdbc) {
    this.repository = repository;
    this.mapper = mapper;
    this.json = json;
    this.jdbc = jdbc;
  }

  @Override
  public void append(AuditEntry entry) {
    repository.saveAndFlush(mapper.toEntity(entry, json));
  }

  @Override
  public List<AuditTrailRecord> find(
      AuditTrailFilter filter, AuditTimelineCursor cursor, int limit) {
    StringBuilder sql =
        new StringBuilder(
            """
        SELECT id, occurred_at, source, action, actor_account_id, tenant_id, target_type,
               target_id, correlation_id, reason, changes
        FROM platform.audit_trail
        WHERE occurred_at >= :from AND occurred_at < :to
        """);
    MapSqlParameterSource params =
        new MapSqlParameterSource("limit", limit)
            .addValue("from", Timestamp.from(filter.from()))
            .addValue("to", Timestamp.from(filter.to()));
    addFilter(sql, params, "correlation_id", filter.correlationId());
    addFilter(sql, params, "target_id", filter.targetId());
    addFilter(sql, params, "tenant_id", filter.tenantId());
    addFilter(sql, params, "actor_account_id", filter.actorId());
    if (cursor != null) {
      sql.append(" AND (occurred_at, id) < (:time, :id)");
      params.addValue("time", Timestamp.from(cursor.occurredAt())).addValue("id", cursor.id());
    }
    sql.append(" ORDER BY occurred_at DESC, id DESC LIMIT :limit");
    return jdbc.query(sql.toString(), params, this::read);
  }

  private void addFilter(
      StringBuilder sql, MapSqlParameterSource params, String column, Object value) {
    if (value != null) {
      sql.append(" AND ").append(column).append(" = :").append(column);
      params.addValue(column, value);
    }
  }

  private AuditTrailRecord read(ResultSet row, int index) throws SQLException {
    JsonNode changes = json.readTree(row.getString("changes"));
    return new AuditTrailRecord(
        row.getObject("id", UUID.class),
        row.getTimestamp("occurred_at").toInstant(),
        AuditSource.valueOf(row.getString("source")),
        row.getString("action"),
        row.getObject("actor_account_id", UUID.class),
        row.getObject("tenant_id", UUID.class),
        row.getString("target_type"),
        row.getString("target_id"),
        row.getString("correlation_id"),
        row.getString("reason"),
        snapshot(changes.get("previous")),
        snapshot(changes.get("next")));
  }

  private Map<String, Object> snapshot(JsonNode node) {
    return node == null || node.isNull()
        ? null
        : json.convertValue(
            node, json.getTypeFactory().constructMapType(Map.class, String.class, Object.class));
  }
}
