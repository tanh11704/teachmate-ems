package com.ems.teachmate.moderation.infrastructure.persistence;

import com.ems.teachmate.moderation.application.port.out.ModerationStore;
import com.ems.teachmate.moderation.application.query.ModerationViews.Cursor;
import com.ems.teachmate.moderation.application.query.ModerationViews.Evidence;
import com.ems.teachmate.moderation.domain.model.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcModerationStore implements ModerationStore {
  private static final String APPEAL_CONTEXT =
      """
      SELECT a.*, d.id AS original_id, d.case_id, d.moderator_id, d.action, d.reason,
             d.appeal_id, d.lock_action_id, d.correlation_id, d.decided_at, c.target_id
      FROM moderation.appeals a
      JOIN moderation.decisions d ON d.id = a.decision_id
      JOIN moderation.cases c ON c.id = d.case_id
      """;

  private final NamedParameterJdbcTemplate jdbc;

  JdbcModerationStore(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public ModerationCase lockOrCreateOpenCase(
      ModerationTargetType type, UUID targetId, Instant now) {
    // The partial index arbitrates concurrent inserts. The no-op update locks the winning OPEN row
    // and returns it without a constraint exception aborting the PostgreSQL transaction.
    return jdbc.query(
            """
        INSERT INTO moderation.cases (id,target_type,target_id,status,report_count,opened_at,version)
        VALUES (:id,:type,:target,'OPEN',0,:now,0)
        ON CONFLICT (target_type,target_id) WHERE status='OPEN'
        DO UPDATE SET target_id=EXCLUDED.target_id
        RETURNING *
        """,
            Map.of(
                "id",
                UUID.randomUUID(),
                "type",
                type.name(),
                "target",
                targetId,
                "now",
                timestamp(now)),
            (r, row) -> readCase(r))
        .getFirst();
  }

  @Override
  public Optional<ModerationCase> findCase(UUID caseId) {
    return jdbc
        .query(
            "SELECT * FROM moderation.cases WHERE id=:id",
            Map.of("id", caseId),
            (r, row) -> readCase(r))
        .stream()
        .findFirst();
  }

  @Override
  public Optional<ModerationCase> lockCase(UUID caseId) {
    return jdbc
        .query(
            "SELECT * FROM moderation.cases WHERE id=:id FOR UPDATE",
            Map.of("id", caseId),
            (r, row) -> readCase(r))
        .stream()
        .findFirst();
  }

  @Override
  public List<QueueRow> listCases(CaseStatus status, int limit, Cursor cursor) {
    MapSqlParameterSource params = paging(limit, status, cursor);
    String filter = status == null ? "" : " AND c.status=:status";
    String after = cursor == null ? "" : " AND (c.opened_at,c.id)<(:time,:cursorId)";
    return jdbc.query(
        """
        SELECT c.*, (
          SELECT r.category FROM moderation.reports r WHERE r.case_id=c.id
          GROUP BY r.category ORDER BY count(*) DESC,r.category LIMIT 1
        ) AS top_category
        FROM moderation.cases c WHERE true
        """
            + filter
            + after
            + " ORDER BY c.opened_at DESC,c.id DESC LIMIT :limit",
        params,
        (r, row) -> {
          String category = r.getString("top_category");
          return new QueueRow(
              readCase(r), category == null ? null : ReportCategory.valueOf(category));
        });
  }

  @Override
  public boolean addReport(AbuseReport report) {
    return jdbc.update(
            """
        INSERT INTO moderation.reports (id,case_id,reporter_id,category,description,created_at)
        VALUES (:id,:caseId,:reporter,:category,:description,:createdAt)
        ON CONFLICT (case_id,reporter_id) DO NOTHING
        """,
            new MapSqlParameterSource("id", report.id())
                .addValue("caseId", report.caseId())
                .addValue("reporter", report.reporterId())
                .addValue("category", report.category().name())
                .addValue("description", report.description())
                .addValue("createdAt", timestamp(report.createdAt())))
        == 1;
  }

  @Override
  public void incrementReportCount(UUID caseId) {
    jdbc.update(
        """
        UPDATE moderation.cases SET report_count=report_count+1, version=version+1 WHERE id=:id
        """,
        Map.of("id", caseId));
  }

  @Override
  public List<Evidence> evidence(UUID caseId) {
    return jdbc.query(
        """
        SELECT category,description,created_at FROM moderation.reports WHERE case_id=:id
        ORDER BY created_at,id
        """,
        Map.of("id", caseId),
        (r, row) ->
            new Evidence(
                ReportCategory.valueOf(r.getString("category")),
                r.getString("description"),
                instant(r, "created_at")));
  }

  @Override
  public List<UUID> reporters(UUID caseId) {
    return jdbc.query(
        "SELECT reporter_id FROM moderation.reports WHERE case_id=:id",
        Map.of("id", caseId),
        (r, row) -> uuid(r, "reporter_id"));
  }

  @Override
  public void closeCase(ModerationCase moderationCase) {
    jdbc.update(
        """
        UPDATE moderation.cases SET status=:status, resolved_at=:resolvedAt, version=:version
        WHERE id=:id
        """,
        Map.of(
            "id",
            moderationCase.id(),
            "status",
            moderationCase.status().name(),
            "resolvedAt",
            timestamp(moderationCase.resolvedAt()),
            "version",
            moderationCase.version()));
  }

  @Override
  public void appendDecision(ModerationDecision decision) {
    jdbc.update(
        """
        INSERT INTO moderation.decisions
          (id,case_id,moderator_id,action,reason,appeal_id,lock_action_id,correlation_id,decided_at)
        VALUES (:id,:caseId,:moderator,:action,:reason,:appealId,:lockActionId,:correlation,:decidedAt)
        """,
        new MapSqlParameterSource("id", decision.id())
            .addValue("caseId", decision.caseId())
            .addValue("moderator", decision.moderatorId())
            .addValue("action", decision.action().name())
            .addValue("reason", decision.reason())
            .addValue("appealId", decision.appealId())
            .addValue("lockActionId", decision.lockActionId())
            .addValue("correlation", decision.correlationId())
            .addValue("decidedAt", timestamp(decision.decidedAt())));
  }

  @Override
  public List<ModerationDecision> decisions(UUID caseId) {
    return jdbc.query(
        """
        SELECT * FROM moderation.decisions WHERE case_id=:id ORDER BY decided_at,id
        """,
        Map.of("id", caseId),
        (r, row) -> readDecision(r, "id"));
  }

  @Override
  public Optional<DecisionContext> findDecision(UUID decisionId) {
    return jdbc
        .query(
            """
        SELECT d.*, c.target_id,
          EXISTS (SELECT 1 FROM moderation.appeals a WHERE a.decision_id=d.id) AS already_appealed
        FROM moderation.decisions d
        JOIN moderation.cases c ON c.id=d.case_id WHERE d.id=:id
        """,
            Map.of("id", decisionId),
            (r, row) ->
                new DecisionContext(
                    readDecision(r, "id"), uuid(r, "target_id"), r.getBoolean("already_appealed")))
        .stream()
        .findFirst();
  }

  @Override
  public List<PersonalDecision> decisionsAgainst(UUID targetId) {
    return jdbc.query(
        """
        SELECT d.*, a.id AS my_appeal_id, a.decision_id, a.appellant_id, a.statement, a.status,
               a.resolver_id, a.resolution_reason, a.created_at, a.resolved_at
        FROM moderation.cases c JOIN moderation.decisions d ON d.case_id=c.id
        LEFT JOIN moderation.appeals a ON a.decision_id=d.id
        WHERE c.target_type='ACCOUNT' AND c.target_id=:target AND d.action<>'DISMISS'
        ORDER BY d.decided_at DESC,d.id DESC
        """,
        Map.of("target", targetId),
        (r, row) ->
            new PersonalDecision(
                readDecision(r, "id"),
                uuid(r, "my_appeal_id") == null ? null : readAppeal(r, "my_appeal_id")));
  }

  @Override
  public boolean addAppeal(Appeal appeal) {
    return jdbc.update(
            """
        INSERT INTO moderation.appeals (id,decision_id,appellant_id,statement,status,created_at)
        VALUES (:id,:decision,:appellant,:statement,'OPEN',:createdAt)
        ON CONFLICT (decision_id) DO NOTHING
        """,
            Map.of(
                "id",
                appeal.id(),
                "decision",
                appeal.decisionId(),
                "appellant",
                appeal.appellantId(),
                "statement",
                appeal.statement(),
                "createdAt",
                timestamp(appeal.createdAt())))
        == 1;
  }

  @Override
  public Optional<AppealContext> findAppeal(UUID appealId) {
    return jdbc
        .query(
            APPEAL_CONTEXT + " WHERE a.id=:id",
            Map.of("id", appealId),
            (r, row) -> readAppealContext(r))
        .stream()
        .findFirst();
  }

  @Override
  public List<AppealContext> appealsForCase(UUID caseId) {
    return jdbc.query(
        APPEAL_CONTEXT + " WHERE d.case_id=:id ORDER BY a.created_at,a.id",
        Map.of("id", caseId),
        (r, row) -> readAppealContext(r));
  }

  @Override
  public List<AppealContext> listAppeals(AppealStatus status, int limit, Cursor cursor) {
    MapSqlParameterSource params = paging(limit, status, cursor);
    String filter = status == null ? "" : " AND a.status=:status";
    String after = cursor == null ? "" : " AND (a.created_at,a.id)<(:time,:cursorId)";
    return jdbc.query(
        APPEAL_CONTEXT
            + " WHERE true"
            + filter
            + after
            + " ORDER BY a.created_at DESC,a.id DESC LIMIT :limit",
        params,
        (r, row) -> readAppealContext(r));
  }

  @Override
  public void saveAppealResolution(Appeal appeal) {
    jdbc.update(
        """
        UPDATE moderation.appeals
        SET status=:status, resolver_id=:resolver, resolution_reason=:reason, resolved_at=:resolvedAt
        WHERE id=:id
        """,
        Map.of(
            "id",
            appeal.id(),
            "status",
            appeal.status().name(),
            "resolver",
            appeal.resolverId(),
            "reason",
            appeal.resolutionReason(),
            "resolvedAt",
            timestamp(appeal.resolvedAt())));
  }

  private static MapSqlParameterSource paging(int limit, Enum<?> status, Cursor cursor) {
    MapSqlParameterSource params = new MapSqlParameterSource("limit", limit);
    if (status != null) {
      params.addValue("status", status.name());
    }
    if (cursor != null) {
      params.addValue("time", timestamp(cursor.time())).addValue("cursorId", cursor.id());
    }
    return params;
  }

  private static ModerationCase readCase(ResultSet r) throws SQLException {
    return new ModerationCase(
        uuid(r, "id"),
        ModerationTargetType.valueOf(r.getString("target_type")),
        uuid(r, "target_id"),
        CaseStatus.valueOf(r.getString("status")),
        r.getInt("report_count"),
        instant(r, "opened_at"),
        instant(r, "resolved_at"),
        r.getInt("version"));
  }

  private static ModerationDecision readDecision(ResultSet r, String idColumn) throws SQLException {
    return new ModerationDecision(
        uuid(r, idColumn),
        uuid(r, "case_id"),
        uuid(r, "moderator_id"),
        ModerationAction.valueOf(r.getString("action")),
        r.getString("reason"),
        uuid(r, "appeal_id"),
        uuid(r, "lock_action_id"),
        r.getString("correlation_id"),
        instant(r, "decided_at"));
  }

  private static Appeal readAppeal(ResultSet r, String idColumn) throws SQLException {
    return new Appeal(
        uuid(r, idColumn),
        uuid(r, "decision_id"),
        uuid(r, "appellant_id"),
        r.getString("statement"),
        AppealStatus.valueOf(r.getString("status")),
        uuid(r, "resolver_id"),
        r.getString("resolution_reason"),
        instant(r, "created_at"),
        instant(r, "resolved_at"));
  }

  private static AppealContext readAppealContext(ResultSet r) throws SQLException {
    return new AppealContext(
        readAppeal(r, "id"), readDecision(r, "original_id"), uuid(r, "target_id"));
  }

  private static UUID uuid(ResultSet r, String column) throws SQLException {
    return r.getObject(column, UUID.class);
  }

  private static Instant instant(ResultSet r, String column) throws SQLException {
    Timestamp value = r.getTimestamp(column);
    return value == null ? null : value.toInstant();
  }

  private static Timestamp timestamp(Instant time) {
    return Timestamp.from(time);
  }
}
