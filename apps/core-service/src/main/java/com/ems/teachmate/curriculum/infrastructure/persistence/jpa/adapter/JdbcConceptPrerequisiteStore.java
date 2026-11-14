package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.curriculum.application.port.out.ConceptPrerequisiteStore;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.model.ConceptPrerequisite;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.sql.Timestamp;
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
