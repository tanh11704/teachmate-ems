package com.ems.teachmate.classroom.application.query;

import java.time.Instant;
import java.util.UUID;

public record StudentGroupMemberRow(
    UUID enrollmentId,
    UUID studentId,
    com.ems.teachmate.classroom.domain.model.EnrollmentStatus enrollmentStatus,
    Instant addedAt) {}
