package com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.classroom.application.query.StudentEnrollmentView;
import com.ems.teachmate.classroom.domain.model.EnrollmentStatus;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity.EnrollmentEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface JpaEnrollmentRepository extends JpaRepository<EnrollmentEntity, UUID> {
  Optional<EnrollmentEntity> findByWorkspaceIdAndClassroomIdAndStudentId(
      UUID workspaceId, UUID classroomId, UUID studentId);

  long countByWorkspaceIdAndClassroomIdAndStatus(
      UUID workspaceId, UUID classroomId, EnrollmentStatus status);

  Page<EnrollmentEntity> findByWorkspaceIdAndClassroomIdOrderByJoinedAtAscIdAsc(
      UUID workspaceId, UUID classroomId, Pageable pageable);

  Optional<EnrollmentEntity> findByIdAndWorkspaceIdAndClassroomId(
      UUID id, UUID workspaceId, UUID classroomId);

  Optional<EnrollmentEntity> findByIdAndStudentId(UUID id, UUID studentId);

  @Query(
      "select new com.ems.teachmate.classroom.application.query.StudentEnrollmentView(e.id,c.id,c.name,c.subject,c.status,e.status,e.joinedAt,e.statusChangedAt) from EnrollmentEntity e join ClassroomEntity c on e.workspaceId=c.workspaceId and e.classroomId=c.id where e.studentId=:studentId order by coalesce(e.statusChangedAt,e.joinedAt) desc,e.id desc")
  Page<StudentEnrollmentView> findStudentEnrollments(UUID studentId, Pageable pageable);
}
