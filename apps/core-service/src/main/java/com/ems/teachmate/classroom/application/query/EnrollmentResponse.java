package com.ems.teachmate.classroom.application.query;

import com.ems.teachmate.classroom.domain.model.Enrollment;
import java.time.Instant;
import java.util.UUID;

public record EnrollmentResponse(
    UUID id,
    UUID classroomId,
    UUID studentId,
    String status,
    Instant joinedAt,
    Instant statusChangedAt) {
  public static EnrollmentResponse from(Enrollment enrollment) {
    return new EnrollmentResponse(
        enrollment.id(),
        enrollment.classroomId(),
        enrollment.studentId(),
        enrollment.status().name(),
        enrollment.joinedAt(),
        enrollment.statusChangedAt());
  }
}
