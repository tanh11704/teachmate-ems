package com.ems.teachmate.classroom.application.port.in;

import com.ems.teachmate.classroom.application.query.ClassroomInvitationPage;
import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface ClassroomInvitationUseCase {
  ClassroomInvitationPage list(TenantContext tenant, int page, int size);

  Enrollment accept(TenantContext tenant, UUID invitationId);
}
