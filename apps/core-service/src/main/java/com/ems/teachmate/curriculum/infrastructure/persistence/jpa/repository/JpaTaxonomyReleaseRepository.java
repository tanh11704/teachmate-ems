package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.entity.TaxonomyReleaseEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface JpaTaxonomyReleaseRepository extends Repository<TaxonomyReleaseEntity, UUID> {
  Optional<TaxonomyReleaseEntity> findFirstByOrderByVersionDesc();

  @Query(
      value =
          """
      SELECT release_id AS "releaseId", node_id AS "nodeId", node_type AS "nodeType",
             subject_id AS "subjectId", parent_id AS "parentId", name, description,
             grade_level AS "gradeLevel", framework, status, sort_order AS "sortOrder"
      FROM curriculum.taxonomy_release_nodes WHERE release_id = :releaseId
      ORDER BY sort_order, node_id
      """,
      nativeQuery = true)
  List<NodeSnapshot> findNodes(UUID releaseId);

  interface NodeSnapshot {
    UUID getReleaseId();

    UUID getNodeId();

    String getNodeType();

    UUID getSubjectId();

    UUID getParentId();

    String getName();

    String getDescription();

    String getGradeLevel();

    String getFramework();

    String getStatus();

    int getSortOrder();
  }
}
