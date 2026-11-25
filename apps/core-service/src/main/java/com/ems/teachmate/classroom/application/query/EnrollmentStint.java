package com.ems.teachmate.classroom.application.query;

import java.time.Instant;
import java.util.UUID;

public record EnrollmentStint(
    UUID studentId, Instant startedAt, Instant endedAt, Instant classroomArchivedAt) {}
