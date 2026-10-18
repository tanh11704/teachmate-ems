package com.ems.teachmate.classroom.application.port.in;

import com.ems.teachmate.classroom.application.query.JoinSettingsView;
import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.UUID;

public interface EnrollmentManagementUseCase {
  JoinSettingsView settings(TenantContext tenant, UUID classroomId);

  JoinSettingsView configure(
      TenantContext tenant, UUID classroomId, Integer capacity, Instant expiry);

  JoinSettingsView rotate(TenantContext tenant, UUID classroomId);

  Enrollment restore(TenantContext tenant, UUID classroomId, UUID enrollmentId);

  Enrollment remove(TenantContext tenant, UUID classroomId, UUID enrollmentId);
}
