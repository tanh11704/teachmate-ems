package com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.classroom.application.query.ClassroomJoinSummary;
import com.ems.teachmate.classroom.domain.model.EnrollmentStatus;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity.ClassroomEntity;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;

public interface JpaClassroomRepository extends JpaRepository<ClassroomEntity, UUID> {
  @Query(
      "select c from ClassroomEntity c where c.workspaceId=:ws and (c.createdBy=:acc or exists (select 1 from ClassroomCollaboratorEntity k where k.workspaceId=c.workspaceId and k.classroomId=c.id and k.accountId=:acc and k.status=com.ems.teachmate.classroom.domain.model.CollaboratorStatus.ACTIVE)) order by c.createdAt desc")
  List<ClassroomEntity> findVisible(UUID ws, UUID acc);

  List<ClassroomEntity> findByWorkspaceIdOrderByCreatedAtDesc(UUID workspaceId);

  Optional<ClassroomEntity> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

  boolean existsByIdAndWorkspaceId(UUID id, UUID workspaceId);

  Optional<ClassroomEntity> findByJoinCode(String joinCode);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @QueryHints({
    @QueryHint(name = "jakarta.persistence.lock.timeout", value = "3000"),
    @QueryHint(name = "jakarta.persistence.query.timeout", value = "3000")
  })
  @Query("select classroom from ClassroomEntity classroom where classroom.joinCode = :joinCode")
  Optional<ClassroomEntity> findByJoinCodeForUpdate(String joinCode);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @QueryHints({
    @QueryHint(name = "jakarta.persistence.lock.timeout", value = "3000"),
    @QueryHint(name = "jakarta.persistence.query.timeout", value = "3000")
  })
  @Query(
      "select c from ClassroomEntity c where c.workspaceId = :workspaceId and c.id = :classroomId")
  Optional<ClassroomEntity> lockByWorkspaceIdAndId(UUID workspaceId, UUID classroomId);

  @Query(
      "select new com.ems.teachmate.classroom.application.query.ClassroomJoinSummary(c.id,c.capacity,c.joinCodeExpiresAt,count(e.id)) from ClassroomEntity c left join EnrollmentEntity e on e.classroomId=c.id and e.workspaceId=c.workspaceId and e.status=:status where c.workspaceId=:workspaceId and c.id in :classroomIds group by c.id,c.capacity,c.joinCodeExpiresAt")
  List<ClassroomJoinSummary> joinSummaries(
      UUID workspaceId, List<UUID> classroomIds, EnrollmentStatus status);

  boolean existsByJoinCode(String joinCode);
}
