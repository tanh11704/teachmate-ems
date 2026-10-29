package com.ems.teachmate.classroom.application.query;

import java.time.Instant;
import java.util.UUID;

public record ClassroomInvitationView(
    UUID id,
    UUID classroomId,
    String classroomName,
    String subject,
    Instant createdAt,
    Instant expiresAt) {}
