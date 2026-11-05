package com.ems.teachmate.guardian.application.port.in;

import com.ems.teachmate.guardian.application.command.*;
import com.ems.teachmate.guardian.application.query.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface GuardianInvitationUseCase {
  IssuedGuardianInvitationView createForStudent(CreateStudentGuardianInvitationCommand command);

  IssuedGuardianInvitationView createForSchool(CreateSchoolGuardianInvitationCommand command);

  java.util.List<GuardianInvitationView> listForStudent(TenantContext tenant);

  java.util.List<GuardianInvitationView> listForSchool(TenantContext tenant);

  GuardianInvitationView revokePendingForStudent(TenantContext tenant, UUID invitationId);

  GuardianInvitationView revokePendingForSchool(TenantContext tenant, UUID invitationId);

  LinkedChildView accept(AcceptGuardianInvitationCommand command);
}
