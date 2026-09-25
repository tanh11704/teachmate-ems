package com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity.ClassroomEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaClassroomRepository extends JpaRepository<ClassroomEntity, UUID> {
  List<ClassroomEntity> findByWorkspaceIdOrderByCreatedAtDesc(UUID workspaceId);

  Optional<ClassroomEntity> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

  boolean existsByIdAndWorkspaceId(UUID id, UUID workspaceId);

  boolean existsByJoinCode(String joinCode);
}
