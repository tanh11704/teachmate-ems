package com.ems.teachmate.subscription.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.subscription.infrastructure.persistence.jpa.entity.ActiveStudentSnapshotEntity;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface JpaActiveStudentSnapshotRepository
    extends Repository<ActiveStudentSnapshotEntity, UUID> {
  Optional<ActiveStudentSnapshotEntity> findFirstByWorkspaceIdAndCycleMonthOrderByRevisionDesc(
      UUID workspaceId, LocalDate cycleMonth);
}
