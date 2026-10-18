package com.ems.teachmate.classroom.domain.model;

import com.ems.teachmate.classroom.domain.exception.EnrollmentRejectedException;
import com.ems.teachmate.classroom.domain.exception.EnrollmentRejection;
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
    Instant joinCodeExpiresAt) {
  public void requireOpen(Instant now) {
    if (status == ClassroomStatus.ARCHIVED)
      throw new EnrollmentRejectedException(EnrollmentRejection.CLASSROOM_ARCHIVED);
    if (joinCodeExpiresAt != null && !joinCodeExpiresAt.isAfter(now))
      throw EnrollmentRejectedException.invalidCode();
  }

  // Existing enrollments do not consume another seat; call only for a new enrollment.
  public void requireCapacity(long enrollmentCount) {
    if (capacity != null && enrollmentCount >= capacity)
      throw new EnrollmentRejectedException(EnrollmentRejection.CLASSROOM_FULL);
  }
}
