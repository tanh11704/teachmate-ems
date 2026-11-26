package com.ems.teachmate.classroom.application.query;

import com.ems.teachmate.classroom.domain.model.ClassroomCollaborator;
import com.ems.teachmate.classroom.domain.model.CollaboratorRole;
import com.ems.teachmate.classroom.domain.model.CollaboratorStatus;
import com.ems.teachmate.identity.application.port.in.AccountDirectoryUseCase.StaffIdentity;
import java.time.Instant;
import java.util.UUID;

public record ClassroomCollaboratorView(
    UUID id,
    UUID classroomId,
    CollaboratorRole role,
    CollaboratorStatus status,
    String displayName,
    String maskedEmail,
    Instant invitedAt,
    Instant expiresAt,
    Instant respondedAt) {
  public static ClassroomCollaboratorView from(ClassroomCollaborator c, StaffIdentity identity) {
    return new ClassroomCollaboratorView(
        c.id(),
        c.classroomId(),
        c.role(),
        c.status(),
        identity == null ? null : identity.displayName(),
        identity == null ? null : identity.maskedEmail(),
        c.invitedAt(),
        c.expiresAt(),
        c.respondedAt());
  }
}
