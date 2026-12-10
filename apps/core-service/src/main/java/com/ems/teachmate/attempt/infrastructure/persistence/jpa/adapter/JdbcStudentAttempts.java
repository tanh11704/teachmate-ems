package com.ems.teachmate.attempt.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.assessment.application.port.out.StudentAttempts;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JdbcStudentAttempts implements StudentAttempts {
  private final NamedParameterJdbcTemplate jdbc;

  @Override
  public Map<UUID, Summary> summaries(UUID studentId, Collection<UUID> assignmentIds, Instant now) {
    if (assignmentIds.isEmpty()) return Map.of();
    return jdbc.query(
        """
        SELECT assignment_id, count(*) AS used,
          bool_or(status = 'IN_PROGRESS' AND deadline > :now) AS resumable
        FROM attempt.attempts
        WHERE student_id = :student AND assignment_id IN (:assignments)
        GROUP BY assignment_id
        """,
        Map.of(
            "student", studentId,
            "assignments", assignmentIds,
            "now", now.truncatedTo(ChronoUnit.MICROS).atOffset(ZoneOffset.UTC)),
        rs -> {
          Map<UUID, Summary> summaries = new HashMap<>();
          while (rs.next()) {
            summaries.put(
                rs.getObject("assignment_id", UUID.class),
                new Summary(rs.getInt("used"), rs.getBoolean("resumable")));
          }
          return Map.copyOf(summaries);
        });
  }
}
