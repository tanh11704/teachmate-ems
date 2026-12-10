package com.ems.teachmate.assessment.infrastructure.classroom;

import com.ems.teachmate.assessment.application.port.out.ClassroomRecipients;
import com.ems.teachmate.assessment.domain.exception.*;
import com.ems.teachmate.classroom.application.port.in.*;
import com.ems.teachmate.classroom.application.query.CurrentEnrollment;
import com.ems.teachmate.classroom.domain.exception.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.*;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ClassroomRecipientDirectory implements ClassroomRecipients {
  private final ClassroomAccess access;
  private final StudentEnrollmentUseCase enrollments;

  private <T> T translate(Supplier<T> call) {
    try {
      return call.get();
    } catch (ClassroomNotFoundException e) {
      throw new AssessmentPolicyException(
          AssessmentPolicyError.ASSIGNMENT_CLASSROOM_NOT_FOUND, "classroomId");
    } catch (ClassroomAccessDeniedException | TeacherWorkspaceAccessDeniedException e) {
      throw new AssessmentPolicyException(AssessmentPolicyError.ASSESSMENT_ACCESS_DENIED, null);
    }
  }

  public void requireManageable(TenantContext t, UUID c) {
    translate(
        () -> {
          access.requireManageable(t, c);
          return null;
        });
  }

  public void requireReadable(TenantContext t, UUID c) {
    translate(
        () -> {
          access.requireWorkspaceReadable(t, c);
          return null;
        });
  }

  public boolean isArchived(TenantContext t, UUID c) {
    return translate(() -> access.classroomStatus(t, c).equals("ARCHIVED"));
  }

  public List<CurrentEnrollment> currentEnrollments(TenantContext t, UUID c) {
    return translate(() -> enrollments.currentEnrollments(t, c));
  }

  public Map<UUID, UUID> resolveEnrollments(TenantContext t, UUID c, Collection<UUID> ids) {
    return translate(() -> enrollments.currentStudentsOfEnrollments(t, c, ids));
  }

  @Override
  public boolean hasCurrentEnrollment(UUID studentId, UUID workspaceId, UUID classroomId) {
    return enrollments.hasCurrentEnrollment(studentId, workspaceId, classroomId);
  }
}
