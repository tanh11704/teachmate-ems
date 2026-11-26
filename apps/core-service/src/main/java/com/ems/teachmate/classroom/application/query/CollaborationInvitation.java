package com.ems.teachmate.classroom.application.query;

import com.ems.teachmate.classroom.domain.model.CollaboratorRole;
import java.time.Instant;
import java.util.UUID;

public record CollaborationInvitation(
    UUID id,
    UUID classroomId,
    String classroomName,
    String subject,
    CollaboratorRole role,
    String invitedByDisplayName,
    Instant invitedAt,
    Instant expiresAt) {}
