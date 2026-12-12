package com.ems.teachmate.assessment.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.assessment.application.port.out.StudentAssignmentCatalog;
import com.ems.teachmate.assessment.application.port.out.StudentClassrooms.ClassroomKey;
import com.ems.teachmate.assessment.domain.model.AssessmentType;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JpaStudentAssignmentCatalog implements StudentAssignmentCatalog {
  private static final String PROJECTION =
      """
      SELECT a.id, a.classroom_id, p.title, p.type, a.opens_at, a.closes_at,
             s.duration_seconds, s.max_attempts
      """;

  private static final String ELIGIBLE =
      """
      FROM assessment.assessment_assignment_recipients r
      JOIN assessment.assessment_assignments a
        ON a.workspace_id = r.workspace_id AND a.id = r.assignment_id
      JOIN assessment.assessment_publications p
        ON p.workspace_id = a.workspace_id AND p.id = a.publication_id
      JOIN assessment.policy_snapshots s ON s.workspace_id = p.workspace_id
        AND s.assessment_id = p.assessment_id AND s.version = p.policy_version
      WHERE r.student_id = :studentId AND (a.workspace_id, a.classroom_id) IN (:classrooms)
      """;

  private final NamedParameterJdbcTemplate jdbc;

  @Override
  public Slice page(
      UUID studentId,
      Collection<ClassroomKey> classrooms,
      List<UUID> resumableAfterClose,
      Bucket bucket,
      Instant now,
      int page,
      int size) {
    if (classrooms.isEmpty()) return new Slice(List.of(), 0);
    String openWindow =
        resumableAfterClose.isEmpty()
            ? "a.closes_at > :now"
            : "(a.closes_at > :now OR a.id IN (:resumable))";
    String closedWindow =
        resumableAfterClose.isEmpty()
            ? "a.closes_at <= :now"
            : "a.closes_at <= :now AND a.id NOT IN (:resumable)";
    String window =
        switch (bucket) {
          case UPCOMING -> " AND a.opens_at > :now";
          case OPEN -> " AND a.opens_at <= :now AND " + openWindow;
          case DONE -> " AND " + closedWindow;
        };
    String ordering =
        switch (bucket) {
          case UPCOMING -> " ORDER BY a.opens_at, a.id";
          case OPEN -> " ORDER BY a.closes_at, a.id";
          case DONE -> " ORDER BY a.closes_at DESC, a.id";
        };
    MapSqlParameterSource params =
        scope(studentId, classrooms)
            .addValue("now", now.atOffset(ZoneOffset.UTC))
            .addValue("resumable", resumableAfterClose)
            .addValue("limit", size)
            .addValue("offset", (long) page * size);
    long total = jdbc.queryForObject("SELECT count(*) " + ELIGIBLE + window, params, Long.class);
    List<Row> rows =
        jdbc.query(
            PROJECTION + ELIGIBLE + window + ordering + " LIMIT :limit OFFSET :offset",
            params,
            (rs, rowNum) -> map(rs));
    return new Slice(rows, total);
  }

  @Override
  public Optional<Row> find(
      UUID studentId, UUID assignmentId, Collection<ClassroomKey> classrooms) {
    if (classrooms.isEmpty()) return Optional.empty();
    return jdbc
        .query(
            PROJECTION + ELIGIBLE + " AND a.id = :assignmentId",
            scope(studentId, classrooms).addValue("assignmentId", assignmentId),
            (rs, rowNum) -> map(rs))
        .stream()
        .findFirst();
  }

  private static MapSqlParameterSource scope(UUID studentId, Collection<ClassroomKey> classrooms) {
    return new MapSqlParameterSource("studentId", studentId)
        .addValue(
            "classrooms",
            classrooms.stream()
                .map(key -> new Object[] {key.workspaceId(), key.classroomId()})
                .toList());
  }

  private static Row map(ResultSet rs) throws SQLException {
    return new Row(
        rs.getObject("id", UUID.class),
        rs.getObject("classroom_id", UUID.class),
        rs.getString("title"),
        AssessmentType.valueOf(rs.getString("type")),
        rs.getObject("opens_at", OffsetDateTime.class).toInstant(),
        rs.getObject("closes_at", OffsetDateTime.class).toInstant(),
        rs.getInt("duration_seconds"),
        rs.getInt("max_attempts"));
  }
}
