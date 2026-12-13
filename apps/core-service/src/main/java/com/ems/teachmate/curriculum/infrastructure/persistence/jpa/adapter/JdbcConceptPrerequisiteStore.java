package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.curriculum.application.port.out.ConceptPrerequisiteStore;
import com.ems.teachmate.curriculum.application.query.ConceptLink;
import com.ems.teachmate.curriculum.application.query.ConceptPrerequisiteChainView;
import com.ems.teachmate.curriculum.application.query.ConceptReferenceSource;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumConflictException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.model.ConceptPrerequisite;
import com.ems.teachmate.curriculum.domain.model.PlatformConceptPrerequisite;
import com.ems.teachmate.curriculum.domain.model.TaxonomyPrerequisite;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcConceptPrerequisiteStore implements ConceptPrerequisiteStore {
  private static final String PLATFORM_LINKS =
      """
      , platform_walk AS (
        SELECT edge.platform_concept_id AS id, min(dependent.depth) + 1 AS depth
        FROM (
          SELECT cast(:concept as uuid) AS id, 0 AS depth
          UNION ALL
          SELECT id, depth FROM walk WHERE depth < :depth AND id <> :concept
        ) dependent
        JOIN curriculum.concept_platform_prerequisites edge
          ON edge.concept_id = dependent.id AND edge.workspace_id = :workspace
        GROUP BY edge.platform_concept_id
      ), latest_release AS (
        SELECT id FROM curriculum.taxonomy_releases ORDER BY version DESC LIMIT 1
      ), platform_links AS (
        SELECT c.node_id AS id, c.name,
          CASE WHEN c.status = 'ACTIVE' AND r.id = latest.id THEN 'ACTIVE'
               ELSE 'ARCHIVED' END AS status,
          c.parent_id AS topic_id, lesson.name AS lesson_name, platform_walk.depth,
          s.node_id AS subject_id, s.name AS subject_name, s.grade_level,
          CASE WHEN EXISTS (
            SELECT 1 FROM curriculum.taxonomy_release_nodes latest_subject
            WHERE latest_subject.release_id = latest.id AND latest_subject.node_id = s.node_id
          ) THEN 'ACTIVE' ELSE 'ARCHIVED' END AS subject_status,
          'PLATFORM' AS source
        FROM platform_walk
        JOIN curriculum.taxonomy_release_nodes c
          ON c.node_id = platform_walk.id AND c.node_type = 'CONCEPT'
        JOIN curriculum.taxonomy_releases r ON r.id = c.release_id
        JOIN curriculum.taxonomy_release_nodes lesson
          ON lesson.release_id = c.release_id AND lesson.node_id = c.parent_id
        JOIN curriculum.taxonomy_release_nodes s
          ON s.release_id = c.release_id AND s.node_id = c.subject_id
        CROSS JOIN latest_release latest
        WHERE r.version = (
          SELECT max(nr.version) FROM curriculum.taxonomy_release_nodes n
          JOIN curriculum.taxonomy_releases nr ON nr.id = n.release_id
          WHERE n.node_id = c.node_id AND n.node_type = 'CONCEPT'
        )
      )
      """;
  private final NamedParameterJdbcTemplate jdbc;

  JdbcConceptPrerequisiteStore(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  private MapSqlParameterSource scope(TenantContext tenant) {
    return new MapSqlParameterSource("workspace", tenant.tenantId());
  }

  @Override
  public void lockGraph(TenantContext tenant) {
    jdbc.queryForObject(
        "SELECT 1 FROM pg_advisory_xact_lock(hashtextextended(cast(:workspace as text), 203))",
        scope(tenant),
        Integer.class);
  }

  @Override
  public List<ConceptPrerequisiteChainView.Item> chain(
      TenantContext tenant, UUID conceptId, boolean upstream, int maxDepth) {
    String source = upstream ? "concept_id" : "prerequisite_id";
    String target = upstream ? "prerequisite_id" : "concept_id";
    String sql =
        """
        WITH RECURSIVE walk(id, depth) AS (
          SELECT %s, 1 FROM curriculum.concept_prerequisites
          WHERE workspace_id = :workspace AND %s = :concept
          UNION
          SELECT edge.%s, walk.depth + 1 FROM curriculum.concept_prerequisites edge
          JOIN walk ON edge.%s = walk.id
          WHERE edge.workspace_id = :workspace AND walk.depth < :depth
        ), workspace_links AS (
          SELECT c.id, c.name, c.status, c.topic_id, lesson.name AS lesson_name, min(walk.depth) AS depth,
            s.id AS subject_id, s.name AS subject_name, s.grade_level, s.status AS subject_status,
            'WORKSPACE' AS source
          FROM walk JOIN curriculum.concepts c ON c.id = walk.id
            AND c.workspace_id = :workspace
          JOIN curriculum.topics lesson ON lesson.id = c.topic_id
            AND lesson.workspace_id = :workspace AND lesson.subject_id = c.subject_id
          JOIN curriculum.subjects s ON s.id = c.subject_id AND s.workspace_id = :workspace
          WHERE c.id <> :concept
          GROUP BY c.id, c.name, c.status, c.topic_id, lesson.name, s.id, s.name, s.grade_level, s.status
        )
        """
            .formatted(target, source, target, source);
    // The bounded workspace walk is shared by direct and transitive reads. Platform links are
    // leaves.
    sql += upstream ? PLATFORM_LINKS : "";
    String links =
        upstream
            ? "SELECT * FROM workspace_links UNION ALL SELECT * FROM platform_links"
            : "SELECT * FROM workspace_links";
    sql += "SELECT * FROM (" + links + ") links ORDER BY lower(name), id";
    return jdbc.query(
        sql,
        scope(tenant).addValue("concept", conceptId).addValue("depth", maxDepth),
        (row, index) ->
            new ConceptPrerequisiteChainView.Item(
                new ConceptLink(
                    row.getObject("id", UUID.class),
                    row.getString("name"),
                    row.getString("status"),
                    row.getObject("topic_id", UUID.class),
                    row.getString("lesson_name"),
                    row.getObject("subject_id", UUID.class),
                    row.getString("subject_name"),
                    row.getString("grade_level"),
                    row.getString("subject_status"),
                    ConceptReferenceSource.valueOf(row.getString("source"))),
                row.getInt("depth")));
  }

  @Override
  public List<TaxonomyPrerequisite> findSameSubjectEdges(TenantContext tenant, UUID subjectId) {
    return jdbc.query(
        """
        SELECT prerequisite_id, concept_id FROM curriculum.concept_prerequisites
        WHERE workspace_id = :workspace AND subject_id = :subject
          AND prerequisite_subject_id = :subject
        """,
        scope(tenant).addValue("subject", subjectId),
        (row, index) ->
            new TaxonomyPrerequisite(
                row.getObject("prerequisite_id", UUID.class),
                row.getObject("concept_id", UUID.class)));
  }

  @Override
  public boolean exists(TenantContext tenant, UUID prerequisiteId, UUID conceptId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            """
        SELECT EXISTS (SELECT 1 FROM curriculum.concept_prerequisites
        WHERE workspace_id = :workspace
          AND prerequisite_id = :prerequisite AND concept_id = :concept)
        """,
            scope(tenant).addValue("prerequisite", prerequisiteId).addValue("concept", conceptId),
            Boolean.class));
  }

  @Override
  public int countPrerequisites(TenantContext tenant, UUID conceptId) {
    return jdbc.queryForObject(
        """
        SELECT (SELECT count(*) FROM curriculum.concept_prerequisites
                WHERE workspace_id = :workspace AND concept_id = :concept)
             + (SELECT count(*) FROM curriculum.concept_platform_prerequisites
                WHERE workspace_id = :workspace AND concept_id = :concept)
        """,
        scope(tenant).addValue("concept", conceptId),
        Integer.class);
  }

  @Override
  public boolean leadsTo(TenantContext tenant, UUID fromId, UUID toId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            """
        WITH RECURSIVE reachable(id) AS (
          SELECT concept_id FROM curriculum.concept_prerequisites
          WHERE workspace_id = :workspace AND prerequisite_id = :from
          UNION
          SELECT edge.concept_id FROM curriculum.concept_prerequisites edge
          JOIN reachable ON edge.prerequisite_id = reachable.id
          WHERE edge.workspace_id = :workspace
        ) SELECT EXISTS (SELECT 1 FROM reachable WHERE id = :to)
        """,
            scope(tenant).addValue("from", fromId).addValue("to", toId),
            Boolean.class));
  }

  @Override
  public void add(TenantContext tenant, ConceptPrerequisite prerequisite) {
    if (!tenant.tenantId().equals(prerequisite.workspaceId()))
      throw new CurriculumAccessDeniedException();
    jdbc.update(
        """
        INSERT INTO curriculum.concept_prerequisites
          (workspace_id, subject_id, prerequisite_subject_id, prerequisite_id, concept_id, created_by, created_at)
        VALUES (:workspace, :subject, :prerequisiteSubject, :prerequisite, :concept, :actor, :at)
        """,
        scope(tenant)
            .addValue("subject", prerequisite.subjectId())
            .addValue("prerequisiteSubject", prerequisite.prerequisiteSubjectId())
            .addValue("prerequisite", prerequisite.prerequisiteId())
            .addValue("concept", prerequisite.conceptId())
            .addValue("actor", prerequisite.createdBy())
            .addValue("at", Timestamp.from(prerequisite.createdAt())));
  }

  @Override
  public void remove(TenantContext tenant, UUID prerequisiteId, UUID conceptId) {
    jdbc.update(
        """
        DELETE FROM curriculum.concept_prerequisites
        WHERE workspace_id = :workspace
          AND prerequisite_id = :prerequisite AND concept_id = :concept
        """,
        scope(tenant).addValue("prerequisite", prerequisiteId).addValue("concept", conceptId));
  }

  @Override
  public boolean platformExists(TenantContext tenant, UUID platformConceptId, UUID conceptId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            """
            SELECT EXISTS (SELECT 1 FROM curriculum.concept_platform_prerequisites
            WHERE workspace_id = :workspace
              AND platform_concept_id = :platformConcept AND concept_id = :concept)
            """,
            scope(tenant)
                .addValue("platformConcept", platformConceptId)
                .addValue("concept", conceptId),
            Boolean.class));
  }

  @Override
  public void addPlatform(TenantContext tenant, PlatformConceptPrerequisite prerequisite) {
    if (!tenant.tenantId().equals(prerequisite.workspaceId()))
      throw new CurriculumAccessDeniedException();
    try {
      jdbc.update(
          """
          INSERT INTO curriculum.concept_platform_prerequisites
            (workspace_id, subject_id, platform_concept_id, concept_id, created_by, created_at)
          VALUES (:workspace, :subject, :platformConcept, :concept, :actor, :at)
          """,
          scope(tenant)
              .addValue("subject", prerequisite.subjectId())
              .addValue("platformConcept", prerequisite.platformConceptId())
              .addValue("concept", prerequisite.conceptId())
              .addValue("actor", prerequisite.createdBy())
              .addValue("at", Timestamp.from(prerequisite.createdAt())));
    } catch (DataIntegrityViolationException exception) {
      // Selection uses only the release. The FK covers a platform identity deleted since
      // publication.
      if (exception.getCause() instanceof SQLException cause && "23503".equals(cause.getSQLState()))
        throw new CurriculumConflictException(CurriculumErrorCode.PREREQUISITE_CONCEPT_ARCHIVED);
      throw exception;
    }
  }

  @Override
  public void removePlatform(TenantContext tenant, UUID platformConceptId, UUID conceptId) {
    jdbc.update(
        """
        DELETE FROM curriculum.concept_platform_prerequisites
        WHERE workspace_id = :workspace
          AND platform_concept_id = :platformConcept AND concept_id = :concept
        """,
        scope(tenant)
            .addValue("platformConcept", platformConceptId)
            .addValue("concept", conceptId));
  }
}
