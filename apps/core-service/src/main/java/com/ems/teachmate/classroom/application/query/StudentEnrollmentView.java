package com.ems.teachmate.classroom.application.query;

import com.ems.teachmate.classroom.domain.model.ClassroomStatus;
import com.ems.teachmate.classroom.domain.model.EnrollmentStatus;
import java.time.Instant;
import java.util.UUID;

public record StudentEnrollmentView(
    UUID id,
    UUID classroomId,
    String classroomName,
    String subject,
    ClassroomStatus classroomStatus,
    EnrollmentStatus status,
    Instant joinedAt,
    Instant statusChangedAt) {}
