package com.ems.teachmate.identity.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.WorkspaceEntity;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaWorkspaceRepository extends JpaRepository<WorkspaceEntity, UUID> {}
