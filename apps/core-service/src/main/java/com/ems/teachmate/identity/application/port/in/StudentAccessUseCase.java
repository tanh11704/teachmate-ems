package com.ems.teachmate.identity.application.port.in;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface StudentAccessUseCase {
  boolean canJoinClassroom(TenantContext tenant);

  boolean canRestoreClassroomEnrollment(UUID studentId);

  boolean isSuspended(UUID studentId, UUID workspaceId);
}
