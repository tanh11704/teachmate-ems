package com.ems.teachmate.classroom.application.port.in;

import com.ems.teachmate.classroom.application.query.EnrollmentView;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;

public interface ClassroomRosterUseCase {
  List<EnrollmentView> roster(TenantContext tenant, UUID classroomId);
}
