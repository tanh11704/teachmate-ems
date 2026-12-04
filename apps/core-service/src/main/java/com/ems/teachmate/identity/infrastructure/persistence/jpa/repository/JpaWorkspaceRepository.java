package com.ems.teachmate.identity.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.WorkspaceEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface JpaWorkspaceRepository extends JpaRepository<WorkspaceEntity, UUID> {
  @Query("select w.id from WorkspaceEntity w where w.type = PLATFORM and w.status = ACTIVE")
  Optional<UUID> platformWorkspaceId();
}
