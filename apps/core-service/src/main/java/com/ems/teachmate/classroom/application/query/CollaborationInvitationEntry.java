package com.ems.teachmate.classroom.application.query;

import com.ems.teachmate.classroom.domain.model.CollaboratorRole;
import java.time.Instant;
import java.util.UUID;

/**
 * Tenant-scoped inbox projection; inviter identity is resolved through the identity public port.
 */
public record CollaborationInvitationEntry(
    UUID id,
    UUID classroomId,
    String classroomName,
    String subject,
    CollaboratorRole role,
    UUID invitedBy,
    Instant invitedAt,
    Instant expiresAt) {}
