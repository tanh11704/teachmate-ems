package com.ems.teachmate.classroom.application.port.in;

import com.ems.teachmate.classroom.application.query.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.*;

/**
 * TM-59 must persist its own recipient snapshot plus stable groupId at publish time, and still
 * check StudentEnrollmentUseCase.hasCurrentEnrollment. Empty groups return empty lists. Historical
 * membership does not establish historical enrollment eligibility.
 */
public interface StudentGroupRecipientQuery {
  List<UUID> currentRecipientStudentIds(TenantContext tenant, UUID classroomId, UUID groupId);

  List<UUID> memberStudentIdsAt(TenantContext tenant, UUID classroomId, UUID groupId, Instant at);
}
