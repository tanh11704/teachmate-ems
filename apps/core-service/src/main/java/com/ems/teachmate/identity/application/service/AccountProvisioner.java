package com.ems.teachmate.identity.application.service;

import com.ems.teachmate.identity.application.port.out.MembershipStore;
import com.ems.teachmate.identity.application.port.out.WorkspaceStore;
import com.ems.teachmate.identity.domain.model.Account;
import com.ems.teachmate.identity.domain.model.Membership;
import com.ems.teachmate.identity.domain.model.MembershipStatus;
import com.ems.teachmate.identity.domain.model.OnboardingIntent;
import com.ems.teachmate.identity.domain.model.WorkspaceProfile;
import com.ems.teachmate.identity.domain.model.WorkspaceType;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class AccountProvisioner {
  private final MembershipStore memberships;
  private final WorkspaceStore workspaces;
  private final Clock clock;

  void provisionPersonalWorkspace(Account account, OnboardingIntent intent) {
    Instant now = clock.instant();
    WorkspaceProfile workspace =
        workspaces.create(
            new WorkspaceProfile(
                UUID.randomUUID(), "Không gian cá nhân", WorkspaceType.PERSONAL, now));
    memberships.create(
        new Membership(
            UUID.randomUUID(),
            account.id(),
            workspace.id(),
            intent.initialRoleCode(),
            MembershipStatus.ACTIVE,
            now));
  }
}
