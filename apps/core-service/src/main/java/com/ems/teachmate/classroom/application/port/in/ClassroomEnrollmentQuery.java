package com.ems.teachmate.classroom.application.port.in;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

/** TM-37 integration contract. Implement with live tenant-scoped enrollment data. */
public interface ClassroomEnrollmentQuery {
  boolean isActive(TenantContext tenant, UUID classroomId, UUID studentId);
}
