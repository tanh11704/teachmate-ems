package com.ems.teachmate.attempt.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.attempt.application.port.in.SubmitAttempt.Receipt;
import com.ems.teachmate.attempt.application.port.out.AttemptSubmissionStore;
import com.ems.teachmate.attempt.domain.model.Attempt;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JdbcAttemptSubmissionStore implements AttemptSubmissionStore {
  private final NamedParameterJdbcTemplate jdbc;

  @Override
  public Optional<Submission> find(Attempt attempt) {
    return jdbc
        .query(
            """
        SELECT r.idempotency_key, r.payload_hash, r.submitted_at, r.correlation_id
        FROM attempt.submission_receipts r
        JOIN attempt.attempts a ON a.workspace_id = r.workspace_id AND a.id = r.attempt_id
        WHERE r.workspace_id = :workspace AND r.attempt_id = :id AND a.student_id = :student
        """,
            Map.of(
                "workspace",
                attempt.workspaceId(),
                "id",
                attempt.id(),
                "student",
                attempt.studentId()),
            (rs, row) ->
                new Submission(
                    rs.getObject("idempotency_key", UUID.class),
                    rs.getString("payload_hash"),
                    new Receipt(
                        attempt.id(),
                        rs.getObject("submitted_at", OffsetDateTime.class).toInstant(),
                        rs.getString("correlation_id"))))
        .stream()
        .findFirst();
  }

  @Override
  public void insert(Attempt attempt, Submission submission) {
    jdbc.update(
        """
        INSERT INTO attempt.submission_receipts (
          workspace_id, attempt_id, idempotency_key, payload_hash, submitted_at, correlation_id
        ) VALUES (:workspace, :id, :key, :hash, :submittedAt, :correlation)
        """,
        new MapSqlParameterSource()
            .addValue("workspace", attempt.workspaceId())
            .addValue("id", attempt.id())
            .addValue("key", submission.key())
            .addValue("hash", submission.payloadHash())
            .addValue("submittedAt", submission.receipt().submittedAt().atOffset(ZoneOffset.UTC))
            .addValue("correlation", submission.receipt().correlationId()));
  }
}
