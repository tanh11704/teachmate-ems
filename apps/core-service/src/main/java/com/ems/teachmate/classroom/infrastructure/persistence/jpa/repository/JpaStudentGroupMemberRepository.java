package com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.classroom.application.query.StudentGroupMemberRow;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity.StudentGroupMemberEntity;
import java.time.Instant;
import java.util.*;
import org.springframework.data.jpa.repository.*;

public interface JpaStudentGroupMemberRepository
    extends JpaRepository<StudentGroupMemberEntity, UUID> {
  List<StudentGroupMemberEntity> findByWorkspaceIdAndGroupIdAndRemovedAtIsNull(
      UUID workspaceId, UUID groupId);

  Optional<StudentGroupMemberEntity>
      findByWorkspaceIdAndClassroomIdAndGroupIdAndEnrollmentIdAndRemovedAtIsNull(
          UUID workspaceId, UUID classroomId, UUID groupId, UUID enrollmentId);

  @Query(
      """
 select new com.ems.teachmate.classroom.application.query.StudentGroupMemberRow(m.enrollmentId,m.studentId,e.status,m.addedAt)
 from StudentGroupMemberEntity m join EnrollmentEntity e on e.workspaceId=m.workspaceId and e.classroomId=m.classroomId and e.id=m.enrollmentId
 where m.workspaceId=:workspaceId and m.groupId=:groupId and m.removedAt is null order by m.addedAt,m.id
 """)
  List<StudentGroupMemberRow> activeMembers(UUID workspaceId, UUID groupId);

  @Query(
      """
 select distinct m.studentId from StudentGroupMemberEntity m
 join EnrollmentEntity e on e.workspaceId=m.workspaceId and e.classroomId=m.classroomId and e.id=m.enrollmentId
 join ClassroomEntity c on c.workspaceId=e.workspaceId and c.id=e.classroomId
 join EnrollmentPeriodEntity p on p.workspaceId=e.workspaceId and p.enrollmentId=e.id
 where m.workspaceId=:workspaceId and m.classroomId=:classroomId and m.groupId=:groupId and m.removedAt is null
 and e.status=com.ems.teachmate.classroom.domain.model.EnrollmentStatus.ACTIVE
 and c.status=com.ems.teachmate.classroom.domain.model.ClassroomStatus.ACTIVE and p.endedAt is null
 order by m.studentId
 """)
  List<UUID> currentRecipients(UUID workspaceId, UUID classroomId, UUID groupId);

  @Query(
      "select distinct m.studentId from StudentGroupMemberEntity m where m.workspaceId=:workspaceId and m.groupId=:groupId and m.addedAt<=:at and (m.removedAt is null or m.removedAt>:at) order by m.studentId")
  List<UUID> membersAt(UUID workspaceId, UUID groupId, Instant at);
}
