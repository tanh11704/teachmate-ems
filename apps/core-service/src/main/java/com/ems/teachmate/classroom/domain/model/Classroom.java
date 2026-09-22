package com.ems.teachmate.classroom.domain.model;

import java.time.Instant;
import java.util.UUID;

public record Classroom(
    UUID id,
    UUID workspaceId,
    UUID createdBy,
    String name,
    String subject,
    String gradeLevel,
    String joinCode,
    ClassroomStatus status,
    Instant createdAt) {}
