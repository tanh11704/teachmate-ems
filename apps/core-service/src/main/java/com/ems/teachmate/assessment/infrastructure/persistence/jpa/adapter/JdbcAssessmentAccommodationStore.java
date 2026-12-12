package com.ems.teachmate.assessment.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.assessment.application.port.out.AssessmentAccommodationStore;
import com.ems.teachmate.assessment.domain.model.AssessmentAccommodationRevision;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JdbcAssessmentAccommodationStore implements AssessmentAccommodationStore {
  private final NamedParameterJdbcTemplate jdbc;

  @Override
  public boolean lockRecipient(UUID workspaceId, UUID assignmentId, UUID studentId) {
    return Boolean.TRUE.equals(
        jdbc.query(
            """
        SELECT 1 FROM assessment.assessment_assignment_recipients
        WHERE workspace_id = :workspace AND assignment_id = :assignment AND student_id = :student
        FOR NO KEY UPDATE
        """,
            scope(workspaceId, assignmentId, studentId),
            (ResultSetExtractor<Boolean>) rs -> rs.next()));
  }

  @Override
  public int maxExtraTimeSeconds(int durationSeconds) {
    return jdbc.queryForObject(
        "SELECT assessment.max_extra_time_seconds(:duration)",
        Map.of("duration", durationSeconds),
        Integer.class);
  }

  @Override
  public Optional<AssessmentAccommodationRevision> latest(
      UUID workspaceId, UUID assignmentId, UUID studentId) {
    return jdbc
        .query(
            """
        SELECT id, previous_extra_time_seconds, extra_time_seconds, reason, configured_by, configured_at
        FROM assessment.assignment_accommodation_revisions
        WHERE workspace_id = :workspace AND assignment_id = :assignment AND student_id = :student
        ORDER BY revision_number DESC LIMIT 1
        """,
            scope(workspaceId, assignmentId, studentId),
            (rs, row) ->
                new AssessmentAccommodationRevision(
                    rs.getObject("id", UUID.class),
                    rs.getInt("previous_extra_time_seconds"),
                    rs.getInt("extra_time_seconds"),
                    rs.getString("reason"),
                    rs.getObject("configured_by", UUID.class),
                    rs.getObject("configured_at", OffsetDateTime.class).toInstant()))
        .stream()
        .findFirst();
  }

  @Override
  public void append(
      UUID workspaceId,
      UUID assignmentId,
      UUID studentId,
      AssessmentAccommodationRevision revision) {
    jdbc.update(
        """
        INSERT INTO assessment.assignment_accommodation_revisions
          (id, workspace_id, assignment_id, student_id, previous_extra_time_seconds,
           extra_time_seconds, reason, configured_by, configured_at)
        VALUES (:id, :workspace, :assignment, :student, :previous, :extra, :reason, :actor, :at)
        """,
        new MapSqlParameterSource(scope(workspaceId, assignmentId, studentId))
            .addValue("id", revision.id())
            .addValue("previous", revision.previousExtraTimeSeconds())
            .addValue("extra", revision.extraTimeSeconds())
            .addValue("reason", revision.reason())
            .addValue("actor", revision.configuredBy())
            .addValue("at", revision.configuredAt().atOffset(ZoneOffset.UTC)));
  }

  private static Map<String, UUID> scope(UUID workspace, UUID assignment, UUID student) {
    return Map.of("workspace", workspace, "assignment", assignment, "student", student);
  }
}
