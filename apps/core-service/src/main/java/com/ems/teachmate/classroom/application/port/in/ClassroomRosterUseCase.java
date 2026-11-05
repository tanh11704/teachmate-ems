package com.ems.teachmate.classroom.application.port.in;

import com.ems.teachmate.classroom.application.query.EnrollmentPageView;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface ClassroomRosterUseCase {
  EnrollmentPageView roster(TenantContext tenant, UUID classroomId, int page, int size);
}
