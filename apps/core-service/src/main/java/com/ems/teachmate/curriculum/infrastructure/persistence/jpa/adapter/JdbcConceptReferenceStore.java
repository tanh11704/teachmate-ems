package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.curriculum.application.port.out.ConceptReferenceStore;
import com.ems.teachmate.curriculum.application.query.ConceptReference;
import com.ems.teachmate.curriculum.application.query.ConceptReferenceSource;
import com.ems.teachmate.curriculum.domain.model.PlatformWorkspace;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcConceptReferenceStore implements ConceptReferenceStore {
  private final NamedParameterJdbcTemplate jdbc;

  JdbcConceptReferenceStore(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<ConceptReference> lockSelectableInWorkspace(
      TenantContext tenant, Collection<UUID> conceptIds) {
    return workspace(tenant, conceptIds, true);
  }

  @Override
  public List<ConceptReference> workspaceLabels(TenantContext tenant, Collection<UUID> conceptIds) {
    return workspace(tenant, conceptIds, false);
  }

  private List<ConceptReference> workspace(
      TenantContext tenant, Collection<UUID> conceptIds, boolean selectableOnly) {
    // Platform-workspace concepts are drafts; questions there map them via the published source.
    if (conceptIds.isEmpty() || PlatformWorkspace.ID.equals(tenant.tenantId())) return List.of();
    String sql =
        """
        SELECT c.id, c.name, s.name AS subject_name, ch.name AS chapter_name,
               l.name AS lesson_name, (c.status = 'ACTIVE' AND s.status = 'ACTIVE') AS selectable
        FROM curriculum.concepts c
        JOIN curriculum.subjects s ON s.id = c.subject_id AND s.workspace_id = c.workspace_id
        JOIN curriculum.topics l ON l.id = c.topic_id AND l.workspace_id = c.workspace_id
        JOIN curriculum.topics ch ON ch.id = l.parent_id AND ch.workspace_id = c.workspace_id
        WHERE c.workspace_id = :workspace AND c.id IN (:ids)
        """;
    if (selectableOnly) sql += " AND c.status = 'ACTIVE' AND s.status = 'ACTIVE'";
    // Only concepts are locked: also locking the subject would invert curriculum's subject -> node
    // lock order and risk deadlocks. A subject archived concurrently after this check is accepted.
    sql += " ORDER BY c.id" + (selectableOnly ? " FOR SHARE OF c" : "");
    return query(
        sql,
        new MapSqlParameterSource("ids", conceptIds).addValue("workspace", tenant.tenantId()),
        ConceptReferenceSource.WORKSPACE);
  }

  @Override
  public List<ConceptReference> selectablePlatform(Collection<UUID> conceptIds) {
    return platform(conceptIds, true, true);
  }

  @Override
  public List<ConceptReference> platformLabels(Collection<UUID> conceptIds) {
    return platform(conceptIds, false, true);
  }

  @Override
  public List<ConceptReference> selectablePlatformRelease(Collection<UUID> conceptIds) {
    return platform(conceptIds, true, false);
  }

  @Override
  public List<ConceptReference> platformReleaseLabels(Collection<UUID> conceptIds) {
    return platform(conceptIds, false, false);
  }

  private List<ConceptReference> platform(
      Collection<UUID> conceptIds, boolean selectableOnly, boolean requireDraftIdentity) {
    if (conceptIds.isEmpty()) return List.of();
    String draftIdentityCheck =
        requireDraftIdentity
            ? """
              AND EXISTS (SELECT 1 FROM curriculum.concepts d
                          WHERE d.id = c.node_id AND d.workspace_id = :platform)
              """
            : "";
    String sql =
        """
        WITH refs AS (
          SELECT c.node_id AS id, c.name, s.name AS subject_name, ch.name AS chapter_name,
                 l.name AS lesson_name,
                 (c.status = 'ACTIVE'
                  AND r.version = (SELECT max(version) FROM curriculum.taxonomy_releases)
                  %s) AS selectable
          FROM curriculum.taxonomy_release_nodes c
          JOIN curriculum.taxonomy_releases r ON r.id = c.release_id
          JOIN curriculum.taxonomy_release_nodes s
            ON s.release_id = c.release_id AND s.node_id = c.subject_id
          JOIN curriculum.taxonomy_release_nodes l
            ON l.release_id = c.release_id AND l.node_id = c.parent_id
          JOIN curriculum.taxonomy_release_nodes ch
            ON ch.release_id = c.release_id AND ch.node_id = l.parent_id
          WHERE c.node_type = 'CONCEPT' AND c.node_id IN (:ids)
            AND r.version = (
              SELECT max(nr.version) FROM curriculum.taxonomy_release_nodes n
              JOIN curriculum.taxonomy_releases nr ON nr.id = n.release_id
              WHERE n.node_id = c.node_id AND n.node_type = 'CONCEPT')
        )
        SELECT * FROM refs
        """
            .formatted(draftIdentityCheck);
    if (selectableOnly) sql += " WHERE selectable";
    MapSqlParameterSource parameters = new MapSqlParameterSource("ids", conceptIds);
    if (requireDraftIdentity) parameters.addValue("platform", PlatformWorkspace.ID);
    return query(sql + " ORDER BY id", parameters, ConceptReferenceSource.PLATFORM);
  }

  private List<ConceptReference> query(
      String sql, MapSqlParameterSource parameters, ConceptReferenceSource source) {
    return jdbc.query(
        sql,
        parameters,
        (row, index) ->
            new ConceptReference(
                row.getObject("id", UUID.class),
                row.getString("name"),
                row.getString("subject_name"),
                row.getString("chapter_name"),
                row.getString("lesson_name"),
                source,
                row.getBoolean("selectable")));
  }
}
