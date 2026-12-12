package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.curriculum.application.port.out.ConceptPrerequisiteStore;
import com.ems.teachmate.curriculum.application.query.ConceptLink;
import com.ems.teachmate.curriculum.application.query.ConceptPrerequisiteChainView;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.model.ConceptPrerequisite;
import com.ems.teachmate.curriculum.domain.model.TaxonomyPrerequisite;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcConceptPrerequisiteStore implements ConceptPrerequisiteStore {
  private final NamedParameterJdbcTemplate jdbc;

  JdbcConceptPrerequisiteStore(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  private MapSqlParameterSource scope(TenantContext tenant, UUID subjectId) {
    return new MapSqlParameterSource("workspace", tenant.tenantId()).addValue("subject", subjectId);
  }

  @Override
  public List<ConceptPrerequisiteChainView.Item> chain(
      TenantContext tenant, UUID subjectId, UUID conceptId, boolean upstream, int maxDepth) {
    String source = upstream ? "concept_id" : "prerequisite_id";
    String target = upstream ? "prerequisite_id" : "concept_id";
    String sql =
        """
        WITH RECURSIVE walk(id, depth) AS (
          SELECT %s, 1 FROM curriculum.concept_prerequisites
          WHERE workspace_id = :workspace AND subject_id = :subject AND %s = :concept
          UNION
          SELECT edge.%s, walk.depth + 1 FROM curriculum.concept_prerequisites edge
          JOIN walk ON edge.%s = walk.id
          WHERE edge.workspace_id = :workspace AND edge.subject_id = :subject AND walk.depth < :depth
        )
        SELECT c.id, c.name, c.status, c.topic_id, lesson.name AS lesson_name, min(walk.depth) AS depth
        FROM walk JOIN curriculum.concepts c ON c.id = walk.id
          AND c.workspace_id = :workspace AND c.subject_id = :subject
        JOIN curriculum.topics lesson ON lesson.id = c.topic_id
          AND lesson.workspace_id = :workspace AND lesson.subject_id = :subject
        WHERE c.id <> :concept
        GROUP BY c.id, c.name, c.status, c.topic_id, lesson.name
        ORDER BY lower(c.name), c.id
        """
            .formatted(target, source, target, source);
    return jdbc.query(
        sql,
        scope(tenant, subjectId).addValue("concept", conceptId).addValue("depth", maxDepth),
        (row, index) ->
            new ConceptPrerequisiteChainView.Item(
                new ConceptLink(
                    row.getObject("id", UUID.class),
                    row.getString("name"),
                    row.getString("status"),
                    row.getObject("topic_id", UUID.class),
                    row.getString("lesson_name")),
                row.getInt("depth")));
  }

  @Override
  public List<TaxonomyPrerequisite> findBySubject(TenantContext tenant, UUID subjectId) {
    return jdbc.query(
        """
        SELECT prerequisite_id, concept_id FROM curriculum.concept_prerequisites
        WHERE workspace_id = :workspace AND subject_id = :subject
        """,
        scope(tenant, subjectId),
        (row, index) ->
            new TaxonomyPrerequisite(
                row.getObject("prerequisite_id", UUID.class),
                row.getObject("concept_id", UUID.class)));
  }

  @Override
  public boolean exists(TenantContext tenant, UUID subjectId, UUID prerequisiteId, UUID conceptId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            """
        SELECT EXISTS (SELECT 1 FROM curriculum.concept_prerequisites
        WHERE workspace_id = :workspace AND subject_id = :subject
          AND prerequisite_id = :prerequisite AND concept_id = :concept)
        """,
            scope(tenant, subjectId)
                .addValue("prerequisite", prerequisiteId)
                .addValue("concept", conceptId),
            Boolean.class));
  }

  @Override
  public int countPrerequisites(TenantContext tenant, UUID subjectId, UUID conceptId) {
    return jdbc.queryForObject(
        """
        SELECT count(*) FROM curriculum.concept_prerequisites
        WHERE workspace_id = :workspace AND subject_id = :subject AND concept_id = :concept
        """,
        scope(tenant, subjectId).addValue("concept", conceptId),
        Integer.class);
  }

  @Override
  public boolean leadsTo(TenantContext tenant, UUID subjectId, UUID fromId, UUID toId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            """
        WITH RECURSIVE reachable(id) AS (
          SELECT concept_id FROM curriculum.concept_prerequisites
          WHERE workspace_id = :workspace AND subject_id = :subject AND prerequisite_id = :from
          UNION
          SELECT edge.concept_id FROM curriculum.concept_prerequisites edge
          JOIN reachable ON edge.prerequisite_id = reachable.id
          WHERE edge.workspace_id = :workspace AND edge.subject_id = :subject
        ) SELECT EXISTS (SELECT 1 FROM reachable WHERE id = :to)
        """,
            scope(tenant, subjectId).addValue("from", fromId).addValue("to", toId),
            Boolean.class));
  }

  @Override
  public void add(TenantContext tenant, ConceptPrerequisite prerequisite) {
    if (!tenant.tenantId().equals(prerequisite.workspaceId()))
      throw new CurriculumAccessDeniedException();
    jdbc.update(
        """
        INSERT INTO curriculum.concept_prerequisites
          (workspace_id, subject_id, prerequisite_id, concept_id, created_by, created_at)
        VALUES (:workspace, :subject, :prerequisite, :concept, :actor, :at)
        """,
        scope(tenant, prerequisite.subjectId())
            .addValue("prerequisite", prerequisite.prerequisiteId())
            .addValue("concept", prerequisite.conceptId())
            .addValue("actor", prerequisite.createdBy())
            .addValue("at", Timestamp.from(prerequisite.createdAt())));
  }

  @Override
  public void remove(TenantContext tenant, UUID subjectId, UUID prerequisiteId, UUID conceptId) {
    jdbc.update(
        """
        DELETE FROM curriculum.concept_prerequisites
        WHERE workspace_id = :workspace AND subject_id = :subject
          AND prerequisite_id = :prerequisite AND concept_id = :concept
        """,
        scope(tenant, subjectId)
            .addValue("prerequisite", prerequisiteId)
            .addValue("concept", conceptId));
  }
}
