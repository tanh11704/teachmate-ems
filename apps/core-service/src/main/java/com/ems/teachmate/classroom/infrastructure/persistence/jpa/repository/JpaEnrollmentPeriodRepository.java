package com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity.EnrollmentPeriodEntity;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaEnrollmentPeriodRepository extends JpaRepository<EnrollmentPeriodEntity, UUID> {
  Optional<EnrollmentPeriodEntity> findByWorkspaceIdAndEnrollmentIdAndEndedAtIsNull(
      UUID workspaceId, UUID enrollmentId);

  List<EnrollmentPeriodEntity> findByWorkspaceIdAndEnrollmentIdInOrderByStartedAtAscIdAsc(
      UUID workspaceId, Collection<UUID> enrollmentIds);
}
