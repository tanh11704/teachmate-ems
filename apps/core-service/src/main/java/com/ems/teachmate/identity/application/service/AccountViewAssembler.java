package com.ems.teachmate.identity.application.service;

import com.ems.teachmate.identity.application.port.out.MembershipStore;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.identity.application.port.out.WorkspaceStore;
import com.ems.teachmate.identity.application.query.AccountView;
import com.ems.teachmate.identity.application.query.AccountView.MembershipView;
import com.ems.teachmate.identity.domain.model.Account;
import com.ems.teachmate.identity.domain.model.Membership;
import com.ems.teachmate.identity.domain.model.WorkspaceProfile;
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
                entry ->
                    new MembershipView(
                        entry.getKey(),
                        workspaceById.get(entry.getKey()).name(),
                        workspaceById.get(entry.getKey()).type(),
                        entry.getValue(),
                        entry.getValue().stream()
                            .map(rbac::findPortalByRole)
                            .collect(Collectors.toCollection(LinkedHashSet::new)),
                        effectivePermissions.getOrDefault(entry.getKey(), Set.of())))
            .toList();
    return AccountView.from(account, views);
  }
}
