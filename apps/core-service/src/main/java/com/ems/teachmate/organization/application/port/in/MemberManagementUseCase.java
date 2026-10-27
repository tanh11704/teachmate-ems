package com.ems.teachmate.organization.application.port.in;

import com.ems.teachmate.organization.application.command.ChangeMemberRoleCommand;
import com.ems.teachmate.organization.application.command.ChangeMemberStatusCommand;
import com.ems.teachmate.organization.application.query.MemberView;
import com.ems.teachmate.organization.application.query.MembershipChangeView;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;

public interface MemberManagementUseCase {
  List<MemberView> findAll(TenantContext tenant);

  MemberView changeRole(ChangeMemberRoleCommand command);

  MemberView changeStatus(ChangeMemberStatusCommand command);

  List<MembershipChangeView> history(TenantContext tenant, UUID membershipId);
}
