package com.ems.teachmate.assessment.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.util.*;
import org.springframework.data.jpa.repository.*;

public interface DiagnosticRepository extends JpaRepository<DiagnosticEntity, UUID> {
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<DiagnosticEntity> findByWorkspaceIdAndId(UUID workspaceId, UUID id);

  List<DiagnosticEntity> findByWorkspaceIdOrderByCreatedAtDesc(UUID workspaceId);

  List<DiagnosticEntity> findByWorkspaceIdAndStudentIdOrderByCreatedAtDesc(
      UUID workspaceId, UUID studentId);
}
