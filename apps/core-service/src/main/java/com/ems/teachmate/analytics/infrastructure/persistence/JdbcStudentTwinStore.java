package com.ems.teachmate.analytics.infrastructure.persistence;

import com.ems.teachmate.analytics.application.port.out.StudentTwinStore;
import com.ems.teachmate.analytics.domain.model.ConceptEvidence;
import com.ems.teachmate.analytics.domain.model.ConceptTwinState;
import com.ems.teachmate.analytics.domain.model.ConceptTwinState.Estimate;
import com.ems.teachmate.analytics.domain.model.EvidenceQuality;
import com.ems.teachmate.analytics.domain.model.EvidenceSource;
import com.ems.teachmate.analytics.domain.model.Maturity;
import com.ems.teachmate.analytics.domain.model.TwinScope;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JdbcStudentTwinStore implements StudentTwinStore {
  private static final String STUDENT =
      """
      workspace_id = :workspace AND classroom_id = :classroom AND student_id = :student
      """;

  private final NamedParameterJdbcTemplate jdbc;

  @Override
  public void lock(TwinScope scope) {
    // Serialize evidence and revision writes for a single twin across Kafka and reconciliation.
    jdbc.query(
        """
        SELECT pg_advisory_xact_lock(hashtextextended(
            'student-twin:' || CAST(:workspace AS text) || ':' || CAST(:classroom AS text)
            || ':' || CAST(:student AS text), 0))
        """,
        scope(scope),
        (rs, row) -> 0);
  }

  @Override
  public boolean hasEvidence(TwinScope scope, UUID attemptId, int scoreVersion) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM analytics.twin_evidence WHERE "
                + STUDENT
                + " AND attempt_id = :attempt AND score_version = :version)",
            scope(scope).addValue("attempt", attemptId).addValue("version", scoreVersion),
            Boolean.class));
  }

  @Override
  public Set<UUID> insertEvidence(List<ConceptEvidence> rows) {
    Set<UUID> inserted = new HashSet<>();
    for (ConceptEvidence row : rows) {
      int count =
          jdbc.update(
              """
          INSERT INTO analytics.twin_evidence (
            workspace_id, classroom_id, student_id, concept_id, concept_name, subject_name,
            attempt_id, score_version, assignment_id, assessment_id, publication_id, source_type,
            assignment_kind, item_count, answered_count, unanswered_count, pending_review_count,
            earned_score, max_score, quality, observed_at, recorded_at, source_event_id, policy_version)
          VALUES (
            :workspace, :classroom, :student, :concept, :name, :subject, :attempt, :version,
            :assignment, :assessment, :publication, :source, :kind, :items, :answered, :unanswered,
            :pending, :earned, :max, :quality, :observed, :recorded, :event, :policy)
          ON CONFLICT (workspace_id, attempt_id, score_version, concept_id) DO NOTHING
          """,
              scope(row.scope())
                  .addValue("concept", row.conceptId())
                  .addValue("name", row.conceptName())
                  .addValue("subject", row.subjectName())
                  .addValue("attempt", row.attemptId())
                  .addValue("version", row.scoreVersion())
                  .addValue("assignment", row.assignmentId())
                  .addValue("assessment", row.assessmentId())
                  .addValue("publication", row.publicationId())
                  .addValue("source", row.sourceType().name())
                  .addValue("kind", row.assignmentKind())
                  .addValue("items", row.itemCount())
                  .addValue("answered", row.answeredCount())
                  .addValue("unanswered", row.unansweredCount())
                  .addValue("pending", row.pendingReviewCount())
                  .addValue("earned", row.earnedScore())
                  .addValue("max", row.maxScore())
                  .addValue("quality", row.quality().name())
                  .addValue("observed", utc(row.observedAt()))
                  .addValue("recorded", utc(row.recordedAt()))
                  .addValue("event", row.sourceEventId())
                  .addValue("policy", row.policyVersion()));
      if (count == 1) inserted.add(row.conceptId());
    }
    return inserted;
  }

  @Override
  public List<ConceptEvidence> evidenceFor(TwinScope scope, Set<UUID> concepts) {
    String filter = concepts.isEmpty() ? "" : " AND concept_id IN (:concepts)";
    return jdbc.query(
        "SELECT * FROM analytics.twin_evidence WHERE "
            + STUDENT
            + filter
            + " ORDER BY observed_at DESC, attempt_id DESC, score_version DESC",
        scope(scope).addValue("concepts", concepts),
        (rs, row) -> evidence(scope, rs));
  }

  @Override
  public void appendState(TwinScope scope, ConceptTwinState state) {
    jdbc.update(
        """
        INSERT INTO analytics.twin_concept_states (
          workspace_id, classroom_id, student_id, concept_id, revision, maturity, policy_version,
          attempt_count, valid_item_count, mastery_estimate, as_of, computed_at, trigger_attempt_id)
        SELECT :workspace, :classroom, :student, :concept, COALESCE(MAX(revision), 0) + 1,
          :maturity, :policy, :attempts, :items, :mastery, :asOf, :computed, :trigger
        FROM analytics.twin_concept_states WHERE
        """
            + STUDENT
            + " AND concept_id = :concept",
        scope(scope)
            .addValue("concept", state.conceptId())
            .addValue("maturity", state.estimate().maturity().name())
            .addValue("policy", state.policyVersion())
            .addValue("attempts", state.estimate().attemptCount())
            .addValue("items", state.estimate().validItemCount())
            .addValue("mastery", state.estimate().masteryEstimate())
            .addValue("asOf", utc(state.asOf()))
            .addValue("computed", utc(state.computedAt()))
            .addValue("trigger", state.triggerAttemptId()));
  }

  @Override
  public Map<UUID, ConceptTwinState> latestStates(TwinScope scope, Set<UUID> concepts) {
    if (concepts.isEmpty()) return Map.of();
    return jdbc
        .query(
            "SELECT DISTINCT ON (concept_id) * FROM analytics.twin_concept_states WHERE "
                + STUDENT
                + " AND concept_id IN (:concepts) ORDER BY concept_id, revision DESC",
            scope(scope).addValue("concepts", concepts),
            (rs, row) -> state(rs))
        .stream()
        .collect(Collectors.toMap(ConceptTwinState::conceptId, Function.identity()));
  }

  @Override
  public List<ConceptTwinState> stateHistory(TwinScope scope) {
    return jdbc.query(
        "SELECT * FROM analytics.twin_concept_states WHERE "
            + STUDENT
            + " ORDER BY concept_id, revision DESC",
        scope(scope),
        (rs, row) -> state(rs));
  }

  @Override
  public List<ConceptLabel> classroomConcepts(UUID workspaceId, UUID classroomId) {
    return jdbc.query(
        """
        SELECT concept_id, concept_name, subject_name FROM (
          SELECT DISTINCT ON (concept_id) concept_id, concept_name, subject_name
          FROM analytics.twin_evidence
          WHERE workspace_id = :workspace AND classroom_id = :classroom
          ORDER BY concept_id, observed_at DESC, attempt_id DESC, score_version DESC
        ) concepts ORDER BY subject_name, concept_name, concept_id
        """,
        Map.of("workspace", workspaceId, "classroom", classroomId),
        (rs, row) ->
            new ConceptLabel(
                id(rs, "concept_id"), rs.getString("concept_name"), rs.getString("subject_name")));
  }

  private static ConceptEvidence evidence(TwinScope scope, ResultSet rs) throws SQLException {
    return new ConceptEvidence(
        scope,
        id(rs, "concept_id"),
        rs.getString("concept_name"),
        rs.getString("subject_name"),
        id(rs, "attempt_id"),
        rs.getInt("score_version"),
        id(rs, "assignment_id"),
        id(rs, "assessment_id"),
        id(rs, "publication_id"),
        EvidenceSource.valueOf(rs.getString("source_type")),
        rs.getString("assignment_kind"),
        rs.getInt("item_count"),
        rs.getInt("answered_count"),
        rs.getInt("unanswered_count"),
        rs.getInt("pending_review_count"),
        rs.getBigDecimal("earned_score"),
        rs.getBigDecimal("max_score"),
        EvidenceQuality.valueOf(rs.getString("quality")),
        instant(rs, "observed_at"),
        instant(rs, "recorded_at"),
        id(rs, "source_event_id"),
        rs.getString("policy_version"));
  }

  private static ConceptTwinState state(ResultSet rs) throws SQLException {
    return new ConceptTwinState(
        id(rs, "concept_id"),
        rs.getString("policy_version"),
        new Estimate(
            Maturity.valueOf(rs.getString("maturity")),
            rs.getInt("attempt_count"),
            rs.getInt("valid_item_count"),
            rs.getBigDecimal("mastery_estimate")),
        instant(rs, "as_of"),
        instant(rs, "computed_at"),
        id(rs, "trigger_attempt_id"));
  }

  private static MapSqlParameterSource scope(TwinScope scope) {
    return new MapSqlParameterSource("workspace", scope.workspaceId())
        .addValue("classroom", scope.classroomId())
        .addValue("student", scope.studentId());
  }

  private static UUID id(ResultSet rs, String column) throws SQLException {
    return rs.getObject(column, UUID.class);
  }

  private static OffsetDateTime utc(Instant value) {
    return value.atOffset(ZoneOffset.UTC);
  }

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    return rs.getObject(column, OffsetDateTime.class).toInstant();
  }
}
