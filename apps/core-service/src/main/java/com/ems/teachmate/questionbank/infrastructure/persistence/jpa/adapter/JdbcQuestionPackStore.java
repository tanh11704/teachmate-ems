package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.questionbank.application.port.in.QuestionPackAuthoring.Candidate;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackAuthoring.DraftSummary;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackAuthoring.Page;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackReview.ReviewSummary;
import com.ems.teachmate.questionbank.application.port.out.QuestionPackStore;
import com.ems.teachmate.questionbank.domain.model.QuestionPack;
import com.ems.teachmate.questionbank.domain.model.QuestionPack.Item;
import com.ems.teachmate.questionbank.domain.model.QuestionPack.Publication;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

@Repository
@RequiredArgsConstructor
class JdbcQuestionPackStore implements QuestionPackStore {
  private final JdbcTemplate jdbc;
  private final ObjectMapper json;

  @Override
  public Page<DraftSummary> list(UUID workspaceId, int page, int size) {
    return page(
        jdbc.query(
            """
        SELECT p.id, p.draft->>'title', p.draft->>'subject',
          jsonb_array_length(p.draft->'items'), p.updated_at, p.draft->>'status'
        FROM questionbank.question_packs p
        WHERE p.workspace_id=? AND NOT EXISTS (
          SELECT 1 FROM questionbank.question_pack_versions v
          WHERE v.workspace_id=p.workspace_id AND v.pack_id=p.id
        )
        ORDER BY p.updated_at DESC, p.id DESC LIMIT ? OFFSET ?
        """,
            (rs, row) ->
                new DraftSummary(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getInt(4),
                    rs.getTimestamp(5).toInstant(),
                    QuestionPack.Status.valueOf(rs.getString(6))),
            workspaceId,
            size + 1,
            (long) page * size),
        size);
  }

  @Override
  public Page<ReviewSummary> reviewQueue(UUID workspaceId, int page, int size) {
    return page(
        jdbc.query(
            """
        SELECT p.id, p.draft->>'title', p.draft->>'subject', jsonb_array_length(p.draft->'items'),
          (p.draft->>'draftRevision')::integer, (p.draft->>'submittedBy')::uuid, p.updated_at
        FROM questionbank.question_packs p
        WHERE p.workspace_id=? AND p.draft->>'status'='REVIEW' AND NOT EXISTS (
          SELECT 1 FROM questionbank.question_pack_versions v
          WHERE v.workspace_id=p.workspace_id AND v.pack_id=p.id
        )
        ORDER BY p.updated_at, p.id LIMIT ? OFFSET ?
        """,
            (rs, row) ->
                new ReviewSummary(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getInt(4),
                    rs.getInt(5),
                    rs.getObject(6, UUID.class),
                    rs.getTimestamp(7).toInstant()),
            workspaceId,
            size + 1,
            (long) page * size),
        size);
  }

  @Override
  public Page<Candidate> candidates(UUID workspaceId, String query, int page, int size) {
    return page(
        jdbc.query(
            """
        SELECT q.id, q.version, left(q.content, 240), q.subject
        FROM questionbank.questions q
        JOIN questionbank.question_revisions r
          ON (r.workspace_id,r.question_id,r.version)=(q.workspace_id,q.id,q.version)
        WHERE q.workspace_id=? AND q.visibility='PLATFORM'
          AND q.lifecycle IN ('APPROVED','PILOT','CALIBRATED','PRODUCTION')
          AND (nullif(btrim(q.source),'') IS NOT NULL OR nullif(btrim(q.source_document),'') IS NOT NULL)
          AND (strpos(lower(q.content), lower(?)) > 0 OR strpos(lower(q.subject), lower(?)) > 0)
        ORDER BY q.updated_at DESC, q.id DESC LIMIT ? OFFSET ?
        """,
            (rs, row) ->
                new Candidate(
                    rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3), rs.getString(4)),
            workspaceId,
            query,
            query,
            size + 1,
            (long) page * size),
        size);
  }

  private static <T> Page<T> page(List<T> results, int size) {
    return new Page<>(results.subList(0, Math.min(size, results.size())), results.size() > size);
  }

  @Override
  public Optional<QuestionPack> find(UUID workspaceId, UUID packId, boolean lock) {
    String sql = "SELECT draft FROM questionbank.question_packs WHERE workspace_id=? AND id=?";
    return jdbc
        .query(
            lock ? sql + " FOR UPDATE" : sql,
            (rs, row) -> json.readValue(rs.getString(1), QuestionPack.class),
            workspaceId,
            packId)
        .stream()
        .findFirst();
  }

  @Override
  public void save(UUID workspaceId, QuestionPack pack) {
    jdbc.update(
        """
        INSERT INTO questionbank.question_packs (workspace_id,id,draft,updated_at)
        VALUES (?, ?, CAST(? AS jsonb), ?)
        ON CONFLICT (workspace_id, id) DO UPDATE
        SET draft=excluded.draft, updated_at=excluded.updated_at
        """,
        workspaceId,
        pack.id(),
        json.writeValueAsString(pack),
        Timestamp.from(pack.updatedAt()));
    jdbc.update(
        "DELETE FROM questionbank.question_pack_items WHERE workspace_id=? AND pack_id=?",
        workspaceId,
        pack.id());
    if (pack.items().isEmpty()) return;
    jdbc.batchUpdate(
        """
        INSERT INTO questionbank.question_pack_items (workspace_id, pack_id, question_id, question_version)
        VALUES (?, ?, ?, ?)
        """,
        pack.items(),
        pack.items().size(),
        (statement, item) -> {
          statement.setObject(1, workspaceId);
          statement.setObject(2, pack.id());
          statement.setObject(3, item.questionId());
          statement.setInt(4, item.version());
        });
  }

  @Override
  public void saveReviewState(UUID workspaceId, QuestionPack pack) {
    jdbc.update(
        """
        UPDATE questionbank.question_packs SET draft=CAST(? AS jsonb), updated_at=?
        WHERE workspace_id=? AND id=?
        """,
        json.writeValueAsString(pack),
        Timestamp.from(pack.updatedAt()),
        workspaceId,
        pack.id());
  }

  @Override
  public void auditReview(
      UUID workspaceId,
      UUID packId,
      UUID actorId,
      Instant at,
      ReviewAction action,
      int draftRevision,
      String note) {
    jdbc.update(
        """
        INSERT INTO questionbank.question_pack_audit
          (workspace_id, pack_id, actor_id, occurred_at, action, draft_revision, review_note)
        VALUES (?, ?, ?, ?, ?, ?, ?)
        """,
        workspaceId,
        packId,
        actorId,
        Timestamp.from(at),
        action.name(),
        draftRevision,
        note);
  }

  @Override
  public void auditDraft(UUID workspaceId, QuestionPack pack, boolean created) {
    jdbc.update(
        """
        INSERT INTO questionbank.question_pack_audit
          (workspace_id, pack_id, actor_id, occurred_at, action, draft_revision)
        VALUES (?, ?, ?, ?, ?, ?)
        """,
        workspaceId,
        pack.id(),
        pack.updatedBy(),
        Timestamp.from(pack.updatedAt()),
        created ? "DRAFT_CREATED" : "DRAFT_UPDATED",
        pack.draftRevision());
  }

  @Override
  public void audit(
      UUID workspaceId, UUID packId, UUID actorId, Instant at, Action action, Item item) {
    jdbc.update(
        """
        INSERT INTO questionbank.question_pack_audit
          (workspace_id, pack_id, actor_id, occurred_at, action, question_id, question_version,
           rights_basis, evidence_reference)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
        """,
        workspaceId,
        packId,
        actorId,
        Timestamp.from(at),
        action.name(),
        item.questionId(),
        item.version(),
        item.declaration().rightsBasis().name(),
        item.declaration().evidenceReference());
  }

  @Override
  public Optional<Publication> publication(UUID workspaceId, UUID packId) {
    return jdbc
        .query(
            """
        SELECT pack_version, published_at, snapshot FROM questionbank.question_pack_versions
        WHERE workspace_id=? AND pack_id=? ORDER BY pack_version DESC LIMIT 1
        """,
            (rs, row) ->
                new Publication(
                    rs.getInt(1),
                    rs.getTimestamp(2).toInstant(),
                    json.readValue(rs.getString(3), QuestionPack.class)),
            workspaceId,
            packId)
        .stream()
        .findFirst();
  }

  @Override
  public Optional<QuestionPack> publishedSnapshot(UUID workspaceId, UUID packId, int packVersion) {
    return jdbc
        .query(
            """
            SELECT snapshot FROM questionbank.question_pack_versions
            WHERE workspace_id=? AND pack_id=? AND pack_version=?
            """,
            (rs, row) -> json.readValue(rs.getString(1), QuestionPack.class),
            workspaceId,
            packId,
            packVersion)
        .stream()
        .findFirst();
  }

  @Override
  public void appendPublication(UUID workspaceId, UUID packId, Publication publication) {
    jdbc.update(
        """
        INSERT INTO questionbank.question_pack_versions
          (workspace_id, pack_id, pack_version, published_at, snapshot)
        VALUES (?, ?, ?, ?, CAST(? AS jsonb))
        """,
        workspaceId,
        packId,
        publication.packVersion(),
        Timestamp.from(publication.publishedAt()),
        json.writeValueAsString(publication.snapshot()));
  }
}
