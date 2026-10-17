package com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity.ClassroomEntity;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface JpaClassroomRepository extends JpaRepository<ClassroomEntity, UUID> {
  List<ClassroomEntity> findByWorkspaceIdOrderByCreatedAtDesc(UUID workspaceId);

  Optional<ClassroomEntity> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

  boolean existsByIdAndWorkspaceId(UUID id, UUID workspaceId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select classroom from ClassroomEntity classroom where classroom.joinCode = :joinCode")
  Optional<ClassroomEntity> findByJoinCodeForUpdate(String joinCode);

  boolean existsByJoinCode(String joinCode);
}
