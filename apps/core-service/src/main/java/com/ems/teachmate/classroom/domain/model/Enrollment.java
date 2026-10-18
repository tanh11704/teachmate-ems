package com.ems.teachmate.classroom.domain.model;

import java.time.Instant;
import java.util.UUID;

public record Enrollment(
    UUID id,
    UUID classroomId,
    UUID studentId,
    EnrollmentStatus status,
    Instant joinedAt,
    Instant statusChangedAt) {}
