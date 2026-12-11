package com.ems.teachmate.identity.application.service;

import com.ems.teachmate.identity.application.port.out.MembershipStore;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.identity.application.port.out.WorkspaceStore;
import com.ems.teachmate.identity.application.query.AccountView;
import com.ems.teachmate.identity.application.query.AccountView.MembershipView;
import com.ems.teachmate.identity.domain.model.Account;
import com.ems.teachmate.identity.domain.model.Membership;
import com.ems.teachmate.identity.domain.model.Portal;
import com.ems.teachmate.identity.domain.model.WorkspaceProfile;
import com.ems.teachmate.identity.domain.model.WorkspaceType;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class AccountViewAssembler {
  private static final String QUESTION_PACK_AUTHOR = "QUESTION_PACK_AUTHOR";
  private static final String QUESTION_PACK_REVIEW = "QUESTION_PACK_REVIEW";
  private final MembershipStore memberships;
  private final WorkspaceStore workspaces;
  private final RbacStore rbac;

  AccountView assemble(Account account) {
    List<Membership> activeMemberships = memberships.findActiveByAccountId(account.id());
    return assemble(account, activeMemberships, rbac.findEffectiveByAccountId(account.id()));
  }

  AccountView assemble(
      Account account,
      List<Membership> activeMemberships,
      Map<UUID, Set<String>> effectivePermissions) {
    Map<UUID, WorkspaceProfile> workspaceById =
        workspaces.findByIds(activeMemberships.stream().map(Membership::workspaceId).toList());
    List<MembershipView> views =
        activeMemberships.stream()
            .collect(
                Collectors.groupingBy(
                    Membership::workspaceId,
                    LinkedHashMap::new,
                    Collectors.mapping(
                        Membership::role, Collectors.toCollection(LinkedHashSet::new))))
            .entrySet()
            .stream()
            .map(
                entry -> {
                  UUID workspaceId = entry.getKey();
                  WorkspaceProfile workspace = workspaceById.get(workspaceId);
                  Set<String> permissions =
                      effectivePermissions.getOrDefault(workspaceId, Set.of());
                  Set<Portal> portals =
                      entry.getValue().stream()
                          .map(rbac::findPortalByRole)
                          .collect(Collectors.toCollection(LinkedHashSet::new));
                  if (canAccessPackAdmin(workspace, permissions)) portals.add(Portal.ADMIN);
                  return new MembershipView(
                      workspaceId,
                      workspace.name(),
                      workspace.type(),
                      entry.getValue(),
                      portals,
                      permissions);
                })
            .toList();
    return AccountView.from(account, views);
  }

  boolean hasPackAdminPortal(UUID accountId, List<Membership> activeMemberships) {
    Map<UUID, Set<String>> permissions = rbac.findEffectiveByAccountId(accountId);
    Map<UUID, WorkspaceProfile> profiles =
        workspaces.findByIds(
            activeMemberships.stream().map(Membership::workspaceId).distinct().toList());
    return profiles.values().stream()
        .anyMatch(
            workspace ->
                canAccessPackAdmin(workspace, permissions.getOrDefault(workspace.id(), Set.of())));
  }

  private static boolean canAccessPackAdmin(WorkspaceProfile workspace, Set<String> permissions) {
    return workspace.type() == WorkspaceType.PLATFORM
        && (permissions.contains(QUESTION_PACK_AUTHOR)
            || permissions.contains(QUESTION_PACK_REVIEW));
  }
}
