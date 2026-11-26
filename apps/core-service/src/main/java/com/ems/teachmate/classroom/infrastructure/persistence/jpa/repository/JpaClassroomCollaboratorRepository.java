package com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity.ClassroomCollaboratorEntity;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface JpaClassroomCollaboratorRepository
    extends JpaRepository<ClassroomCollaboratorEntity, UUID> {
  Optional<ClassroomCollaboratorEntity> findByWorkspaceIdAndClassroomIdAndId(
      UUID workspaceId, UUID classroomId, UUID id);

  Optional<ClassroomCollaboratorEntity> findByWorkspaceIdAndIdAndAccountId(
      UUID workspaceId, UUID id, UUID accountId);

  @Query(
      "select k from ClassroomCollaboratorEntity k where k.workspaceId=:ws and k.classroomId=:cls and k.accountId=:acc and k.status in (com.ems.teachmate.classroom.domain.model.CollaboratorStatus.PENDING,com.ems.teachmate.classroom.domain.model.CollaboratorStatus.ACTIVE)")
  Optional<ClassroomCollaboratorEntity> live(UUID ws, UUID cls, UUID acc);

  @Query(
      "select k from ClassroomCollaboratorEntity k where k.workspaceId=:ws and k.accountId=:acc and k.classroomId in :ids and k.status=com.ems.teachmate.classroom.domain.model.CollaboratorStatus.ACTIVE")
  List<ClassroomCollaboratorEntity> active(UUID ws, UUID acc, List<UUID> ids);

  @Query(
      "select k from ClassroomCollaboratorEntity k where k.workspaceId=:ws and k.classroomId=:cls and (k.status=com.ems.teachmate.classroom.domain.model.CollaboratorStatus.ACTIVE or (k.status=com.ems.teachmate.classroom.domain.model.CollaboratorStatus.PENDING and k.expiresAt>:now)) order by k.invitedAt,k.id")
  List<ClassroomCollaboratorEntity> forClass(UUID ws, UUID cls, Instant now);

  @Query(
      "select new com.ems.teachmate.classroom.application.query.CollaborationInvitationEntry(k.id,k.classroomId,c.name,c.subject,k.role,k.invitedBy,k.invitedAt,k.expiresAt) from ClassroomCollaboratorEntity k join ClassroomEntity c on c.workspaceId=k.workspaceId and c.id=k.classroomId where k.workspaceId=:ws and k.accountId=:acc and k.status=com.ems.teachmate.classroom.domain.model.CollaboratorStatus.PENDING and k.expiresAt>:now and c.status=com.ems.teachmate.classroom.domain.model.ClassroomStatus.ACTIVE order by k.invitedAt desc,k.id desc")
  Page<com.ems.teachmate.classroom.application.query.CollaborationInvitationEntry> inbox(
      UUID ws, UUID acc, Instant now, Pageable pageable);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      "update ClassroomCollaboratorEntity k set k.status=com.ems.teachmate.classroom.domain.model.CollaboratorStatus.REVOKED, k.revokedAt=:now, k.revokedBy=:actorId where k.workspaceId=:workspaceId and k.accountId=:accountId and k.status in (com.ems.teachmate.classroom.domain.model.CollaboratorStatus.PENDING,com.ems.teachmate.classroom.domain.model.CollaboratorStatus.ACTIVE)")
  int revokeLiveForAccount(UUID workspaceId, UUID accountId, UUID actorId, Instant now);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      "update ClassroomCollaboratorEntity k set k.status=com.ems.teachmate.classroom.domain.model.CollaboratorStatus.EXPIRED where k.workspaceId=:ws and k.classroomId=:cls and k.accountId=:acc and k.status=com.ems.teachmate.classroom.domain.model.CollaboratorStatus.PENDING and k.expiresAt<=:now")
  void expireStale(UUID ws, UUID cls, UUID acc, Instant now);
}
