package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.entity.SubjectEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JpaSubjectRepository extends JpaRepository<SubjectEntity, UUID> {
  Optional<SubjectEntity> findByCode(String code);

  @Modifying(flushAutomatically = true)
  @Query(
      value =
          """
      INSERT INTO curriculum.subjects (id, code, name)
      VALUES (:#{#subject.id}, :#{#subject.code}, :#{#subject.name})
      ON CONFLICT (code) DO NOTHING
      """,
      nativeQuery = true)
  int insertIfAbsent(@Param("subject") SubjectEntity subject);
}
