package com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity.JoinConsentEntity;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaJoinConsentRepository
    extends JpaRepository<JoinConsentEntity, JoinConsentEntity.ConsentId> {
  boolean existsByWorkspaceIdAndStudentIdAndRevokedAtIsNull(UUID workspaceId, UUID studentId);
}
