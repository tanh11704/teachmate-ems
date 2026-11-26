package com.ems.teachmate.classroom.domain.model;

import com.ems.teachmate.classroom.domain.exception.ClassroomCollaboratorRejectedException;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

public record ClassroomCollaborator(
    UUID id,
    UUID workspaceId,
    UUID classroomId,
    UUID accountId,
    CollaboratorRole role,
    CollaboratorStatus status,
    UUID invitedBy,
    Instant invitedAt,
    Instant expiresAt,
    Instant respondedAt,
    Instant revokedAt,
    UUID revokedBy) {
  public static ClassroomCollaborator invite(
      UUID workspace,
      UUID classroom,
      UUID account,
      CollaboratorRole role,
      UUID actor,
      Instant now) {
    if (account.equals(actor))
      throw new ClassroomCollaboratorRejectedException(
          "CLASSROOM_COLLABORATOR_INVALID_TARGET", "Không thể mời chính mình.");
    return new ClassroomCollaborator(
        UUID.randomUUID(),
        workspace,
        classroom,
        account,
        role,
        CollaboratorStatus.PENDING,
        actor,
        now,
        now.plus(Duration.ofHours(168)),
        null,
        null,
        null);
  }

  public boolean pendingAt(Instant now) {
    return status == CollaboratorStatus.PENDING && now.isBefore(expiresAt);
  }

  private void requirePending(Instant now) {
    if (status != CollaboratorStatus.PENDING)
      throw new ClassroomCollaboratorRejectedException(
          "CLASSROOM_COLLABORATION_NOT_PENDING", "Lời mời cộng tác không còn chờ phản hồi.");
    if (!pendingAt(now))
      throw new ClassroomCollaboratorRejectedException(
          "CLASSROOM_COLLABORATION_EXPIRED",
          "Lời mời cộng tác đã hết hạn. Vui lòng liên hệ chủ lớp để được mời lại.");
  }

  public ClassroomCollaborator accept(Instant now) {
    if (status == CollaboratorStatus.ACTIVE) return this;
    requirePending(now);
    return state(CollaboratorStatus.ACTIVE, now, null, null);
  }

  public ClassroomCollaborator decline(Instant now) {
    requirePending(now);
    return state(CollaboratorStatus.DECLINED, now, null, null);
  }

  public ClassroomCollaborator revoke(UUID actor, Instant now) {
    if (status != CollaboratorStatus.ACTIVE && status != CollaboratorStatus.PENDING) return this;
    return state(CollaboratorStatus.REVOKED, respondedAt, now, actor);
  }

  public ClassroomCollaborator expire() {
    if (status != CollaboratorStatus.PENDING)
      throw new ClassroomCollaboratorRejectedException(
          "CLASSROOM_COLLABORATION_NOT_PENDING", "Lời mời cộng tác không còn chờ phản hồi.");
    return state(CollaboratorStatus.EXPIRED, respondedAt, null, null);
  }

  private ClassroomCollaborator state(
      CollaboratorStatus next, Instant responded, Instant revoked, UUID actor) {
    return new ClassroomCollaborator(
        id,
        workspaceId,
        classroomId,
        accountId,
        role,
        next,
        invitedBy,
        invitedAt,
        expiresAt,
        responded,
        revoked,
        actor);
  }
}
