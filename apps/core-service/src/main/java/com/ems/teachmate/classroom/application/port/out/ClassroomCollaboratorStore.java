package com.ems.teachmate.classroom.application.port.out;

import com.ems.teachmate.classroom.application.query.CollaborationInvitationEntry;
import com.ems.teachmate.classroom.domain.model.ClassroomCollaborator;
import com.ems.teachmate.classroom.domain.model.CollaboratorRole;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface ClassroomCollaboratorStore {
  int revokeLiveForAccount(UUID workspaceId, UUID accountId, UUID actorId, Instant now);

  ClassroomCollaborator create(ClassroomCollaborator row);

  ClassroomCollaborator save(ClassroomCollaborator row);

  Optional<ClassroomCollaborator> findInClass(
      UUID workspaceId, UUID classroomId, UUID collaboratorId);

  Optional<ClassroomCollaborator> findLive(UUID workspaceId, UUID classroomId, UUID accountId);

  Optional<ClassroomCollaborator> findForAccount(
      UUID workspaceId, UUID collaboratorId, UUID accountId);

  Optional<CollaboratorRole> activeRole(UUID workspaceId, UUID classroomId, UUID accountId);

  Map<UUID, CollaboratorRole> activeRoles(
      UUID workspaceId, UUID accountId, List<UUID> classroomIds);

  List<ClassroomCollaborator> listForClass(UUID workspaceId, UUID classroomId, Instant now);

  InboxPage inbox(UUID workspaceId, UUID accountId, Instant now, int page, int size);

  record InboxPage(
      List<CollaborationInvitationEntry> items, long totalItems, int totalPages, boolean hasNext) {}

  void expireStale(UUID workspaceId, UUID classroomId, UUID accountId, Instant now);
}
