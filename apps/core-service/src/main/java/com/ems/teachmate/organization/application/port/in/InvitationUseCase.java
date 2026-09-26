package com.ems.teachmate.organization.application.port.in;

import com.ems.teachmate.organization.application.command.CreateInvitationCommand;
import com.ems.teachmate.organization.application.query.InvitationView;
import com.ems.teachmate.organization.application.query.IssuedInvitationView;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;

public interface InvitationUseCase {
  IssuedInvitationView create(CreateInvitationCommand command);

  List<InvitationView> findAll(TenantContext tenant);

  InvitationView revoke(TenantContext tenant, UUID invitationId);

  InvitationView accept(UUID accountId, String secret, String correlationId);
}
