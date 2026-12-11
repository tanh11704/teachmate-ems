package com.ems.teachmate.assessment.application.port.out;

import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.classroom.application.query.CurrentEnrollment;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.*;

public interface ClassroomRecipients {
  void requireManageable(TenantContext tenant, UUID classroomId);

  void requireReadable(TenantContext tenant, UUID classroomId);

  boolean isArchived(TenantContext tenant, UUID classroomId);

  List<CurrentEnrollment> currentEnrollments(TenantContext tenant, UUID classroomId);

  Map<UUID, UUID> resolveEnrollments(TenantContext tenant, UUID classroomId, Collection<UUID> ids);

  boolean hasCurrentEnrollment(UUID studentId, UUID workspaceId, UUID classroomId);
}
