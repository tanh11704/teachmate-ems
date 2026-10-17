package com.ems.teachmate.classroom.domain.model;

import java.time.Instant;
import java.util.UUID;

public record JoinTarget(
    UUID id,
    UUID workspaceId,
    String name,
    String subject,
    String gradeLevel,
    ClassroomStatus status,
    Integer capacity,
    Instant joinCodeExpiresAt,
    boolean consentRequired) {}
