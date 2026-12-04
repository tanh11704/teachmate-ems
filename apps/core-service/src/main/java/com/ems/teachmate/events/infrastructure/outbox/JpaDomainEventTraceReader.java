package com.ems.teachmate.events.infrastructure.outbox;

import com.ems.teachmate.events.application.port.out.DomainEventTrace;
import com.ems.teachmate.events.application.port.out.DomainEventTraceQuery;
import com.ems.teachmate.events.application.port.out.DomainEventTraceReader;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JpaDomainEventTraceReader implements DomainEventTraceReader {
  private final NamedParameterJdbcTemplate jdbc;

  public JpaDomainEventTraceReader(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<DomainEventTrace> find(DomainEventTraceQuery query) {
    StringBuilder sql =
        new StringBuilder(
            """
        SELECT event_id, event_type, tenant_id, aggregate_id, correlation_id,
               status, attempts, created_at, published_at
        FROM platform.domain_event_outbox
        WHERE created_at >= :from AND created_at < :to
        """);
    MapSqlParameterSource params =
        new MapSqlParameterSource("limit", query.limit())
            .addValue("from", Timestamp.from(query.from()))
            .addValue("to", Timestamp.from(query.to()));
    addFilter(sql, params, "correlation_id", query.correlationId());
    addFilter(sql, params, "aggregate_id", query.aggregateId());
    addFilter(sql, params, "tenant_id", query.tenantId());
    if (query.cursorAt() != null) {
      sql.append(" AND (created_at, event_id) < (:time, :id)");
      params.addValue("time", Timestamp.from(query.cursorAt())).addValue("id", query.cursorId());
    }
    sql.append(" ORDER BY created_at DESC, event_id DESC LIMIT :limit");
    return jdbc.query(sql.toString(), params, this::read);
  }

  private void addFilter(
      StringBuilder sql, MapSqlParameterSource params, String column, Object value) {
    if (value != null) {
      sql.append(" AND ").append(column).append(" = :").append(column);
      params.addValue(column, value);
    }
  }

  private DomainEventTrace read(ResultSet row, int index) throws SQLException {
    Timestamp published = row.getTimestamp("published_at");
    return new DomainEventTrace(
        row.getObject("event_id", UUID.class),
        row.getString("event_type"),
        row.getObject("tenant_id", UUID.class),
        row.getObject("aggregate_id", UUID.class),
        row.getString("correlation_id"),
        row.getString("status"),
        row.getInt("attempts"),
        row.getTimestamp("created_at").toInstant(),
        published == null ? null : published.toInstant());
  }
}
