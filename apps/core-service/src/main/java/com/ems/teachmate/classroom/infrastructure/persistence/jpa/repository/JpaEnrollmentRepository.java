package com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.classroom.application.query.CurrentEnrollment;
import com.ems.teachmate.classroom.application.query.CurrentStudentClassroom;
import com.ems.teachmate.classroom.application.query.StudentEnrollmentView;
import com.ems.teachmate.classroom.domain.model.EnrollmentStatus;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity.EnrollmentEntity;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface JpaEnrollmentRepository extends JpaRepository<EnrollmentEntity, UUID> {
  java.util.List<EnrollmentEntity> findByWorkspaceIdAndClassroomIdAndIdInAndStatus(
      UUID workspaceId, UUID classroomId, java.util.Collection<UUID> ids, EnrollmentStatus status);

  // Account-scoped gate: use the workspace and classroom resolved by the assignment.
  @Query(
      """
      select count(e) > 0 from EnrollmentEntity e
      join ClassroomEntity c on c.workspaceId = e.workspaceId and c.id = e.classroomId
      join EnrollmentPeriodEntity p on p.workspaceId = c.workspaceId and p.enrollmentId = e.id
      where e.studentId = :studentId and c.workspaceId = :workspaceId and c.id = :classroomId
        and e.status = com.ems.teachmate.classroom.domain.model.EnrollmentStatus.ACTIVE
        and c.status = com.ems.teachmate.classroom.domain.model.ClassroomStatus.ACTIVE
        and p.endedAt is null
      """)
  boolean hasCurrentEnrollment(UUID studentId, UUID workspaceId, UUID classroomId);

  @Query(
      """
      select new com.ems.teachmate.classroom.application.query.CurrentStudentClassroom(c.workspaceId, c.id, c.name, c.subject)
      from EnrollmentEntity e
      join ClassroomEntity c on c.workspaceId = e.workspaceId and c.id = e.classroomId
      join EnrollmentPeriodEntity p on p.workspaceId = e.workspaceId and p.enrollmentId = e.id
      where e.studentId = :studentId
        and e.status = com.ems.teachmate.classroom.domain.model.EnrollmentStatus.ACTIVE
        and c.status = com.ems.teachmate.classroom.domain.model.ClassroomStatus.ACTIVE
        and p.endedAt is null
      order by c.name, c.id
      """)
  List<CurrentStudentClassroom> currentClassrooms(UUID studentId);

  @Query(
      """
      select new com.ems.teachmate.classroom.application.query.CurrentEnrollment(e.id,e.studentId) from EnrollmentEntity e
      join ClassroomEntity c on c.workspaceId = e.workspaceId and c.id = e.classroomId
      join EnrollmentPeriodEntity p on p.workspaceId = e.workspaceId and p.enrollmentId = e.id
      where e.workspaceId = :workspaceId and c.id = :classroomId
        and e.status = com.ems.teachmate.classroom.domain.model.EnrollmentStatus.ACTIVE
        and c.status = com.ems.teachmate.classroom.domain.model.ClassroomStatus.ACTIVE
        and p.endedAt is null
      order by e.joinedAt, e.id
      """)
  List<CurrentEnrollment> currentEnrollments(UUID workspaceId, UUID classroomId);

  @Query(
      """
      select new com.ems.teachmate.classroom.application.query.CurrentEnrollment(e.id,e.studentId) from EnrollmentEntity e
      join ClassroomEntity c on c.workspaceId = e.workspaceId and c.id = e.classroomId
      join EnrollmentPeriodEntity p on p.workspaceId = e.workspaceId and p.enrollmentId = e.id
      where e.workspaceId = :workspaceId and c.id = :classroomId and e.id in :enrollmentIds
        and e.status = com.ems.teachmate.classroom.domain.model.EnrollmentStatus.ACTIVE
        and c.status = com.ems.teachmate.classroom.domain.model.ClassroomStatus.ACTIVE
        and p.endedAt is null
      """)
  List<CurrentEnrollment> currentEnrollmentsByIds(
      UUID workspaceId, UUID classroomId, Collection<UUID> enrollmentIds);

  @Query(
      """
      select e.studentId from EnrollmentEntity e
      join ClassroomEntity c on c.workspaceId = e.workspaceId and c.id = e.classroomId
      join EnrollmentPeriodEntity p on p.workspaceId = e.workspaceId and p.enrollmentId = e.id
      where e.workspaceId = :workspaceId and c.id = :classroomId and e.id = :enrollmentId
        and e.status = com.ems.teachmate.classroom.domain.model.EnrollmentStatus.ACTIVE
        and c.status = com.ems.teachmate.classroom.domain.model.ClassroomStatus.ACTIVE
        and p.endedAt is null
      """)
  Optional<UUID> currentStudentOfEnrollment(UUID workspaceId, UUID classroomId, UUID enrollmentId);

  @Query(
      """
      select e.studentId from EnrollmentEntity e
      where e.workspaceId = :workspaceId and e.classroomId = :classroomId and e.id = :enrollmentId
      """)
  Optional<UUID> studentOfEnrollment(UUID workspaceId, UUID classroomId, UUID enrollmentId);

  Optional<EnrollmentEntity> findByWorkspaceIdAndClassroomIdAndStudentId(
      UUID workspaceId, UUID classroomId, UUID studentId);

  List<EnrollmentEntity> findByWorkspaceIdAndClassroomIdAndStudentIdIn(
      UUID workspaceId, UUID classroomId, Collection<UUID> studentIds);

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
