package com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.classroom.application.query.StudentGroupSummaryView;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity.StudentGroupEntity;
import java.util.*;
import org.springframework.data.jpa.repository.*;

public interface JpaStudentGroupRepository extends JpaRepository<StudentGroupEntity, UUID> {
  Optional<StudentGroupEntity> findByWorkspaceIdAndClassroomIdAndId(
      UUID workspaceId, UUID classroomId, UUID id);

  @Query(
      "select count(g)>0 from StudentGroupEntity g where g.workspaceId=:workspaceId and g.classroomId=:classroomId and lower(g.name)=lower(:name) and (:exceptId is null or g.id<>:exceptId)")
  boolean nameTaken(UUID workspaceId, UUID classroomId, String name, UUID exceptId);

  @Query(
      """
 select new com.ems.teachmate.classroom.application.query.StudentGroupSummaryView(g.id,g.classroomId,g.name,count(e.id),g.createdAt,g.updatedAt)
 from StudentGroupEntity g
 left join StudentGroupMemberEntity m on m.workspaceId=g.workspaceId and m.groupId=g.id and m.removedAt is null
 left join EnrollmentEntity e on e.workspaceId=m.workspaceId and e.classroomId=m.classroomId and e.id=m.enrollmentId and e.status=com.ems.teachmate.classroom.domain.model.EnrollmentStatus.ACTIVE
 where g.workspaceId=:workspaceId and g.classroomId=:classroomId
 group by g.id,g.classroomId,g.name,g.createdAt,g.updatedAt order by lower(g.name),g.id
 """)
  List<StudentGroupSummaryView> summaries(UUID workspaceId, UUID classroomId);
}
