package com.ems.teachmate.telemetry.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.telemetry.application.port.out.TelemetryReceiptStore;
import com.ems.teachmate.telemetry.domain.model.TelemetryEventType;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JdbcTelemetryReceiptStore implements TelemetryReceiptStore {
  private final NamedParameterJdbcTemplate jdbc;

  @Override
  public Set<UUID> claim(
      UUID studentId, List<Receipt> receipts, Instant receivedAt, String correlationId) {
    if (receipts.isEmpty()) return Set.of();

    MapSqlParameterSource parameters =
        new MapSqlParameterSource()
            .addValue("student", studentId)
            .addValue("receivedAt", receivedAt.atOffset(ZoneOffset.UTC))
            .addValue("correlation", correlationId);
    // Claim in a stable order across overlapping batches to avoid lock-order inversions.
    List<Receipt> ordered =
        receipts.stream().sorted(Comparator.comparing(Receipt::eventId)).toList();
    List<String> rows = new ArrayList<>(ordered.size());
    for (int index = 0; index < ordered.size(); index++) {
      Receipt receipt = ordered.get(index);
      rows.add(
          ("(:event%d, :workspace%d, :attempt%d, :student, :type%d, :occurred%d,"
                  + " :receivedAt, :correlation)")
              .formatted(index, index, index, index, index));
      parameters.addValue("event" + index, receipt.eventId());
      parameters.addValue("workspace" + index, receipt.identity().workspaceId());
      parameters.addValue("attempt" + index, receipt.identity().attemptId());
      parameters.addValue("type" + index, receipt.identity().type().wire());
      parameters.addValue("occurred" + index, receipt.occurredAt().atOffset(ZoneOffset.UTC));
    }
    String sql =
        """
        INSERT INTO telemetry.event_receipts
            (event_id, workspace_id, attempt_id, student_id, event_type,
             occurred_at, received_at, correlation_id)
        VALUES %s
        ON CONFLICT (event_id) DO NOTHING
        RETURNING event_id
        """
            .formatted(String.join(", ", rows));
    return Set.copyOf(jdbc.query(sql, parameters, (row, index) -> row.getObject(1, UUID.class)));
  }

  @Override
  public Map<UUID, Identity> find(Set<UUID> workspaceIds, UUID studentId, Set<UUID> eventIds) {
    return jdbc.query(
        """
        SELECT event_id, workspace_id, attempt_id, event_type FROM telemetry.event_receipts
        WHERE workspace_id IN (:workspaces) AND student_id = :student AND event_id IN (:ids)
        """,
        Map.of("workspaces", workspaceIds, "student", studentId, "ids", eventIds),
        rows -> {
          Map<UUID, Identity> result = new HashMap<>();
          while (rows.next()) {
            result.put(
                rows.getObject("event_id", UUID.class),
                new Identity(
                    rows.getObject("workspace_id", UUID.class),
                    rows.getObject("attempt_id", UUID.class),
                    TelemetryEventType.fromWire(rows.getString("event_type")).orElseThrow()));
          }
          return result;
        });
  }

  @Override
  public void release(UUID workspaceId, UUID studentId, UUID eventId) {
    jdbc.update(
        """
        DELETE FROM telemetry.event_receipts
        WHERE workspace_id = :workspace AND student_id = :student AND event_id = :event
        """,
        Map.of("workspace", workspaceId, "student", studentId, "event", eventId));
  }
}
