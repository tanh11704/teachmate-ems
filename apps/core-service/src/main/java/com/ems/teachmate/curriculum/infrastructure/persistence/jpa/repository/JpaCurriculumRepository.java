package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.curriculum.domain.model.CurriculumOwnership;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.entity.CurriculumEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JpaCurriculumRepository extends JpaRepository<CurriculumEntity, UUID> {
  @EntityGraph(attributePaths = "items")
  Optional<CurriculumEntity> findByIdAndOwnership(UUID id, CurriculumOwnership ownership);

  @EntityGraph(attributePaths = "items")
  Optional<CurriculumEntity> findByIdAndOwnershipAndWorkspaceIdAndOwnerAccountId(
      UUID id, CurriculumOwnership ownership, UUID workspaceId, UUID ownerAccountId);

  @EntityGraph(attributePaths = "items")
  Optional<CurriculumEntity> findByCodeAndVersionAndOwnershipAndWorkspaceIdAndOwnerAccountId(
      String code,
      String version,
      CurriculumOwnership ownership,
      UUID workspaceId,
      UUID ownerAccountId);

  @Query(
      """
      SELECT COUNT(c) FROM CurriculumEntity c
      WHERE c.id = :id AND (c.ownership = :platform
        OR (c.workspaceId = :workspace AND c.ownerAccountId = :owner))
      """)
  long countAccessibleSource(
      @Param("id") UUID id,
      @Param("platform") CurriculumOwnership platform,
      @Param("workspace") UUID workspace,
      @Param("owner") UUID owner);

  @Modifying(flushAutomatically = true)
  @Query(
      value =
          """
      INSERT INTO curriculum.curricula
        (id, subject_id, code, name, grade_level, version, ownership,
         workspace_id, owner_account_id, source_curriculum_id, author, source)
      VALUES (:#{#curriculum.id}, :#{#curriculum.subjectId}, :#{#curriculum.code},
              :#{#curriculum.name}, :#{#curriculum.gradeLevel}, :#{#curriculum.version},
              :#{#curriculum.ownership.name()}, :#{#curriculum.workspaceId},
              :#{#curriculum.ownerAccountId}, :#{#curriculum.sourceCurriculumId},
              :#{#curriculum.author}, :#{#curriculum.source})
      ON CONFLICT ON CONSTRAINT uq_curricula_scope_version DO NOTHING
      """,
      nativeQuery = true)
  int insertIfAbsent(@Param("curriculum") CurriculumEntity curriculum);
}
