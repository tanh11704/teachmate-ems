package com.ems.teachmate.classroom.application.port.in;

import com.ems.teachmate.classroom.application.query.ClassroomCollaboratorList;
import com.ems.teachmate.classroom.application.query.ClassroomCollaboratorView;
import com.ems.teachmate.classroom.application.query.CollaborationInvitationPage;
import com.ems.teachmate.classroom.domain.model.CollaboratorRole;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.UUID;

public interface ClassroomCollaboratorUseCase {
  /**
   * Internal membership lifecycle hook, never a user-facing endpoint.
   *
   * <p>The caller MUST already have authorized the membership change for the target workspace and
   * account, derive actorId from its authenticated context, and hold the workspace membership lock
   * in the same transaction. Propagation.MANDATORY enforces transaction participation only; it does
   * not authorize the caller. Future LEFT/deletion flows must satisfy these requirements too.
   */
  int revokeAllForMember(UUID workspaceId, UUID accountId, UUID actorId, Instant now);

  ClassroomCollaboratorList list(TenantContext tenant, UUID classroomId);

  ClassroomCollaboratorView invite(
      TenantContext tenant, UUID classroomId, String email, CollaboratorRole role);

  ClassroomCollaboratorView revoke(TenantContext tenant, UUID classroomId, UUID collaboratorId);

  CollaborationInvitationPage inbox(TenantContext tenant, int page, int size);

  ClassroomCollaboratorView accept(TenantContext tenant, UUID collaboratorId);

  ClassroomCollaboratorView decline(TenantContext tenant, UUID collaboratorId);
}
