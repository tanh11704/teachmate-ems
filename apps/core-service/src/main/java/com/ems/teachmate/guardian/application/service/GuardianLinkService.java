package com.ems.teachmate.guardian.application.service;

import com.ems.teachmate.guardian.application.command.RevokeGuardianLinkCommand;
import com.ems.teachmate.guardian.application.port.in.*;
import com.ems.teachmate.guardian.application.port.out.*;
import com.ems.teachmate.guardian.application.query.*;
import com.ems.teachmate.guardian.domain.exception.*;
import com.ems.teachmate.guardian.domain.model.*;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase.AccountSummary;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GuardianLinkService implements GuardianLinkUseCase {
  private final AccountLookupUseCase accounts;
  private final GuardianLinkStore links;
  private final GuardianInvitationStore invitations;
  private final GuardianAccessUseCase access;
  private final Clock clock;

  public List<LinkedChildView> listChildren(TenantContext tenant) {
    requireRole(tenant, "PARENT", "CHILD_PROGRESS_READ");
    List<GuardianLink> rows = links.findActiveByParent(tenant.accountId());
    Map<UUID, AccountSummary> students =
        accounts.activeAccounts(rows.stream().map(GuardianLink::studentAccountId).toList());
    return rows.stream()
        .filter(l -> students.containsKey(l.studentAccountId()))
        .map(
            l ->
                new LinkedChildView(
                    l.id(),
                    l.studentAccountId(),
                    students.get(l.studentAccountId()).displayName(),
                    l.linkedAt()))
        .toList();
  }

  public LinkedChildView getChild(TenantContext tenant, UUID studentId) {
    if (!access.canReadStudent(tenant, studentId)) throw new GuardianLinkNotFoundException();
    GuardianLink l =
        links
            .findActiveByParentAndStudent(tenant.accountId(), studentId)
            .orElseThrow(GuardianLinkNotFoundException::new);
    AccountSummary student =
        accounts.activeAccount(studentId).orElseThrow(GuardianLinkNotFoundException::new);
    return new LinkedChildView(l.id(), student.id(), student.displayName(), l.linkedAt());
  }

  public List<GuardianLinkHistoryView> historyForParent(TenantContext tenant) {
    requireRole(tenant, "PARENT", "CHILD_PROGRESS_READ");
    return history(links.findHistoryByParent(tenant.accountId()), true);
  }

  public List<GuardianLinkHistoryView> linksForStudent(TenantContext tenant) {
    requireRole(tenant, "STUDENT", "GUARDIAN_LINK_REQUEST");
    return history(links.findAllByStudent(tenant.accountId()), false);
  }

  private List<GuardianLinkHistoryView> history(List<GuardianLink> rows, boolean parent) {
    Map<UUID, AccountSummary> names =
        accounts.activeAccounts(
            rows.stream().map(l -> parent ? l.studentAccountId() : l.parentAccountId()).toList());
    return rows.stream()
        .map(l -> view(l, names.get(parent ? l.studentAccountId() : l.parentAccountId()), !parent))
        .toList();
  }

  private GuardianLinkHistoryView view(
      GuardianLink l, AccountSummary name, boolean includeActiveCounterpart) {
    return new GuardianLinkHistoryView(
        l.id(),
        includeActiveCounterpart && l.status() == GuardianLinkStatus.ACTIVE && name != null
            ? name.id()
            : null,
        name == null ? null : name.displayName(),
        l.status(),
        l.linkedAt(),
        l.revokedAt(),
        l.revokedBy() == null
            ? null
            : (l.revokedBy().equals(l.parentAccountId()) ? "PARENT" : "STUDENT"),
        l.revokeReason());
  }

  @Transactional
  public GuardianLinkHistoryView revoke(RevokeGuardianLinkCommand c) {
    TenantContext tenant = c.tenant();
    GuardianLink initial =
        links
            .findByIdAndParty(c.linkId(), tenant.accountId())
            .orElseThrow(GuardianLinkNotFoundException::new);
    invitations.lockStudent(initial.studentAccountId());
    GuardianLink l =
        links
            .findByIdAndPartyForUpdate(c.linkId(), tenant.accountId())
            .orElseThrow(GuardianLinkNotFoundException::new);
    boolean parent = tenant.accountId().equals(l.parentAccountId());
    String role = parent ? "PARENT" : "STUDENT";
    String permission = parent ? "CHILD_PROGRESS_READ" : "GUARDIAN_LINK_REQUEST";
    if (!accounts.hasActiveRoleAndPermission(
        tenant.accountId(), tenant.tenantId(), role, permission))
      throw new GuardianLinkNotFoundException();
    Instant now = clock.instant();
    GuardianLink revoked =
        links.save(
            l.revoke(now, tenant.accountId(), c.reason() == null ? null : c.reason().trim()));
    // Resolve the bound email from the originating invitation even if the parent is inactive.
    invitations
        .findByIdAndStudent(l.invitationId(), l.studentAccountId())
        .ifPresent(i -> invitations.revokePending(l.studentAccountId(), i.parentEmail(), now));
    return view(
        revoked,
        accounts.activeAccount(parent ? l.studentAccountId() : l.parentAccountId()).orElse(null),
        false);
  }

  private void requireRole(TenantContext t, String role, String permission) {
    if (!accounts.hasActiveRoleAndPermission(t.accountId(), t.tenantId(), role, permission))
      throw new GuardianActionNotAllowedException();
  }
}
