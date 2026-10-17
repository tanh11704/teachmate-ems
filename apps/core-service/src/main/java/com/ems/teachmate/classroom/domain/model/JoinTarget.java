package com.ems.teachmate.classroom.domain.model;

import com.ems.teachmate.classroom.domain.exception.EnrollmentRejectedException;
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
    boolean consentRequired) {
  public void requireOpen(Instant now) {
    if (status == ClassroomStatus.ARCHIVED)
      throw new EnrollmentRejectedException(
          "CLASSROOM_ARCHIVED", "Lớp học đã được lưu trữ, không thể tham gia.");
    if (joinCodeExpiresAt != null && !joinCodeExpiresAt.isAfter(now))
      throw EnrollmentRejectedException.invalidCode();
  }

  public void requireConsent(boolean approved) {
    if (consentRequired && !approved)
      throw new EnrollmentRejectedException(
          "CLASSROOM_CONSENT_REQUIRED",
          "Cần có sự đồng ý hợp lệ trước khi tham gia lớp. Vui lòng liên hệ người giám hộ.");
  }

  // Existing enrollments do not consume another seat; call only for a new enrollment.
  public void requireCapacity(long enrollmentCount) {
    if (capacity != null && enrollmentCount >= capacity)
      throw new EnrollmentRejectedException("CLASSROOM_FULL", "Lớp học đã đủ số lượng học sinh.");
  }
}
