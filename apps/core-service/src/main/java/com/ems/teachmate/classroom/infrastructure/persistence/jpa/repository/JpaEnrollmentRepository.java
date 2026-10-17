package com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity.EnrollmentEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaEnrollmentRepository extends JpaRepository<EnrollmentEntity, UUID> {
  Optional<EnrollmentEntity> findByWorkspaceIdAndClassroomIdAndStudentId(
      UUID workspaceId, UUID classroomId, UUID studentId);

  long countByWorkspaceIdAndClassroomIdAndStatus(UUID workspaceId, UUID classroomId, String status);

  List<EnrollmentEntity> findByWorkspaceIdAndClassroomIdOrderByJoinedAtAscIdAsc(
      UUID workspaceId, UUID classroomId);
}
