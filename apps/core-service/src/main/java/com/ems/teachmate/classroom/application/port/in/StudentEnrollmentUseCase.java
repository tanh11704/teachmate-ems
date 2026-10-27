package com.ems.teachmate.classroom.application.port.in;

import com.ems.teachmate.classroom.application.query.StudentEnrollmentPage;
import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface StudentEnrollmentUseCase {
  boolean hasCurrentEnrollment(UUID studentId, UUID classroomId);

  StudentEnrollmentPage mine(TenantContext tenant, int page, int size);

  Enrollment withdraw(TenantContext tenant, UUID enrollmentId);
}
