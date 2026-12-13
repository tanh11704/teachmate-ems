package com.ems.teachmate.attempt.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.attempt.application.port.out.FeedbackReleaseStore;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JdbcFeedbackReleaseStore implements FeedbackReleaseStore {
  private final NamedParameterJdbcTemplate jdbc;

  @Override
  public Optional<Release> find(UUID workspaceId, UUID assignmentId) {
    return jdbc
        .query(
            """
        SELECT released_at, released_by, correlation_id FROM attempt.feedback_releases
        WHERE workspace_id = :workspace AND assignment_id = :assignment
        """,
            Map.of("workspace", workspaceId, "assignment", assignmentId),
            (rs, row) ->
                new Release(
                    rs.getObject("released_at", OffsetDateTime.class).toInstant(),
                    rs.getObject("released_by", UUID.class),
                    rs.getString("correlation_id")))
        .stream()
        .findFirst();
  }

  @Override
  public boolean insertIfAbsent(UUID workspaceId, UUID assignmentId, Release release) {
    return jdbc.update(
            """
        INSERT INTO attempt.feedback_releases (workspace_id, assignment_id, released_at, released_by, correlation_id)
        VALUES (:workspace, :assignment, :releasedAt, :releasedBy, :correlation)
        ON CONFLICT (workspace_id, assignment_id) DO NOTHING
        """,
            Map.of(
                "workspace",
                workspaceId,
                "assignment",
                assignmentId,
                "releasedAt",
                release.releasedAt().atOffset(ZoneOffset.UTC),
                "releasedBy",
                release.releasedBy(),
                "correlation",
                release.correlationId()))
        == 1;
  }
}
