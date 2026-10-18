package com.ems.teachmate.classroom.application.port.in;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface ClassroomAccess {
  void requireReadable(TenantContext tenant, UUID classroomId);

  void requireManageable(TenantContext tenant, UUID classroomId);
}
