package com.ems.teachmate.classroom.application.query;

import java.time.Instant;
import java.util.UUID;

public record EnrollmentView(
    UUID id,
    UUID classroomId,
    UUID studentId,
    String studentDisplayName,
    String studentEmail,
    String status,
    Instant joinedAt) {}
