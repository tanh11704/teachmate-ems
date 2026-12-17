package com.ems.teachmate.attempt.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.assessment.application.port.out.AttemptOwnership;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JdbcAttemptOwnership implements AttemptOwnership {
  private final NamedParameterJdbcTemplate jdbc;

  @Override
  public boolean isSubmittedSnapshot(
      UUID workspaceId, UUID publicationId, UUID attemptId, UUID studentId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            """
        SELECT EXISTS (
          SELECT 1 FROM attempt.attempts
          WHERE workspace_id = :workspace AND publication_id = :publication AND id = :id
            AND student_id = :student AND status = 'SUBMITTED'
        )
        """,
            Map.of(
                "workspace",
                workspaceId,
                "publication",
                publicationId,
                "id",
                attemptId,
                "student",
                studentId),
            Boolean.class));
  }

  @Override
  public boolean ownsSnapshot(
      UUID workspaceId, UUID publicationId, UUID attemptId, UUID studentId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            """
        SELECT EXISTS (
          SELECT 1 FROM attempt.attempts
          WHERE workspace_id = :workspace AND publication_id = :publication AND id = :id
            AND student_id = :student
        )
        """,
            Map.of(
                "workspace",
                workspaceId,
                "publication",
                publicationId,
                "id",
                attemptId,
                "student",
                studentId),
            Boolean.class));
  }
}
