package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.curriculum.application.port.out.TaxonomyReleaseStore;
import com.ems.teachmate.curriculum.domain.model.TaxonomyPrerequisite;
import com.ems.teachmate.curriculum.domain.model.TaxonomyRelease;
import com.ems.teachmate.curriculum.domain.model.TaxonomyReleaseNode;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.mapper.TaxonomyReleaseMapper;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.repository.JpaTaxonomyReleaseRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaTaxonomyReleaseStore implements TaxonomyReleaseStore {
  private final JpaTaxonomyReleaseRepository repository;
  private final TaxonomyReleaseMapper mapper;
  private final JdbcTemplate jdbc;

  @Override
  public void lockPublishing() {
    jdbc.execute("SELECT pg_advisory_xact_lock(hashtextextended('taxonomy-publish', 160))");
  }

  @Override
  public void create(
      TaxonomyRelease release,
      List<TaxonomyReleaseNode> nodes,
      List<TaxonomyPrerequisite> prerequisites) {
    jdbc.update(
        "INSERT INTO curriculum.taxonomy_releases (id, version, note, published_by, published_at) VALUES (?, ?, ?, ?, ?)",
        release.id(),
        release.version(),
        release.note(),
        release.publishedBy(),
        Timestamp.from(release.publishedAt()));
    jdbc.batchUpdate(
        "INSERT INTO curriculum.taxonomy_release_nodes (release_id, node_id, node_type, subject_id, parent_id, name, description, grade_level, framework, status, sort_order) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
        nodes.stream()
            .map(
                node ->
                    new Object[] {
                      release.id(),
                      node.nodeId(),
                      node.nodeType().name(),
                      node.subjectId(),
                      node.parentId(),
                      node.name(),
                      node.description(),
                      node.gradeLevel(),
                      node.framework(),
                      node.status().name(),
                      node.sortOrder()
                    })
            .toList());
    jdbc.batchUpdate(
        """
        INSERT INTO curriculum.taxonomy_release_prerequisites (release_id, concept_id, prerequisite_id)
        VALUES (?, ?, ?)
        """,
        prerequisites.stream()
            .map(edge -> new Object[] {release.id(), edge.conceptId(), edge.prerequisiteId()})
            .toList());
  }

  @Override
  public List<TaxonomyPrerequisite> findPrerequisites(UUID releaseId) {
    return jdbc.query(
        """
        SELECT prerequisite_id, concept_id FROM curriculum.taxonomy_release_prerequisites
        WHERE release_id = ?
        """,
        JpaTaxonomyReleaseStore::mapPrerequisite,
        releaseId);
  }

  @Override
  public List<TaxonomyPrerequisite> findSubjectPrerequisites(UUID releaseId, UUID subjectId) {
    return jdbc.query(
        """
        SELECT edge.prerequisite_id, edge.concept_id
        FROM curriculum.taxonomy_release_prerequisites edge
        JOIN curriculum.taxonomy_release_nodes node
          ON node.release_id = edge.release_id AND node.node_id = edge.concept_id
        WHERE edge.release_id = ? AND node.subject_id = ?
        """,
        JpaTaxonomyReleaseStore::mapPrerequisite,
        releaseId,
        subjectId);
  }

  private static TaxonomyPrerequisite mapPrerequisite(ResultSet row, int index)
      throws SQLException {
    return new TaxonomyPrerequisite(
        row.getObject("prerequisite_id", UUID.class), row.getObject("concept_id", UUID.class));
  }

  @Override
  public List<TaxonomyRelease> findPage(int page, int size) {
    return jdbc.query(
        "SELECT * FROM curriculum.taxonomy_releases ORDER BY version DESC LIMIT ? OFFSET ?",
        (row, index) ->
            new TaxonomyRelease(
                row.getObject("id", UUID.class),
                row.getInt("version"),
                row.getString("note"),
                row.getObject("published_by", UUID.class),
                row.getTimestamp("published_at").toInstant()),
        size,
        (long) page * size);
  }

  @Override
  public long count() {
    return jdbc.queryForObject("SELECT count(*) FROM curriculum.taxonomy_releases", Long.class);
  }

  @Override
  public Optional<TaxonomyRelease> findLatest() {
    return repository.findFirstByOrderByVersionDesc().map(mapper::toDomain);
  }

  @Override
  public List<TaxonomyReleaseNode> findNodes(UUID releaseId) {
    return repository.findNodes(releaseId).stream().map(mapper::toDomain).toList();
  }

  @Override
  public List<TaxonomyReleaseNode> findSubjects(UUID releaseId) {
    return repository.findSubjects(releaseId).stream().map(mapper::toDomain).toList();
  }

  @Override
  public List<TaxonomyReleaseNode> findSubjectNodes(UUID releaseId, UUID subjectId) {
    return repository.findSubjectNodes(releaseId, subjectId).stream()
        .map(mapper::toDomain)
        .toList();
  }
}
