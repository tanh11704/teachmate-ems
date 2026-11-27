package com.ems.teachmate.classroom.application.port.in;

import com.ems.teachmate.classroom.domain.model.ClassroomAccessLevel;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface ClassroomAccess {
  void requireCreateAccess(TenantContext tenant);

  void requireAdministrable(TenantContext tenant, UUID classroomId);

  ClassroomAccessLevel requireReadable(TenantContext tenant, UUID classroomId);

  void requireWorkspaceReadable(TenantContext tenant, UUID classroomId);

  /** Internal tenant-scoped lookup; callers must authorize their operation before invoking. */
  String classroomStatus(TenantContext tenant, UUID classroomId);

  void requireManageable(TenantContext tenant, UUID classroomId);
}
