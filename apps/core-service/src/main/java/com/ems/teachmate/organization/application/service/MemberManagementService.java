package com.ems.teachmate.organization.application.service;

import com.ems.teachmate.audit.application.command.RecordAuditCommand;
import com.ems.teachmate.audit.application.port.in.AuditTrailRecorder;
import com.ems.teachmate.audit.domain.model.AuditSource;
import com.ems.teachmate.classroom.application.port.in.ClassroomCollaboratorUseCase;
import com.ems.teachmate.identity.application.port.out.AccountStore;
import com.ems.teachmate.identity.application.port.out.MembershipStore;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.identity.domain.exception.MembershipRoleConflictException;
import com.ems.teachmate.identity.domain.model.Account;
import com.ems.teachmate.identity.domain.model.Membership;
import com.ems.teachmate.identity.domain.model.MembershipStatus;
import com.ems.teachmate.identity.domain.model.StaffSeatRoles;
import com.ems.teachmate.organization.application.command.ChangeMemberRoleCommand;
import com.ems.teachmate.organization.application.command.ChangeMemberStatusCommand;
import com.ems.teachmate.organization.application.port.in.MemberManagementUseCase;
import com.ems.teachmate.organization.application.port.out.MembershipChangeStore;
import com.ems.teachmate.organization.application.port.out.OrganizationStore;
import com.ems.teachmate.organization.application.query.MemberView;
import com.ems.teachmate.organization.application.query.MembershipChangeView;
import com.ems.teachmate.organization.domain.exception.LastOwnerRequiredException;
import com.ems.teachmate.organization.domain.exception.MemberAlreadyExistsException;
import com.ems.teachmate.organization.domain.exception.MemberChangeNotAllowedException;
import com.ems.teachmate.organization.domain.exception.MemberNotFoundException;
import com.ems.teachmate.organization.domain.exception.MemberStateConflictException;
import com.ems.teachmate.organization.domain.exception.OrganizationNotFoundException;
import com.ems.teachmate.organization.domain.model.MembershipChange;
import com.ems.teachmate.organization.domain.model.MembershipChangeType;
import com.ems.teachmate.subscription.application.port.in.TenantEntitlementUseCase;
import com.ems.teachmate.subscription.domain.model.QuotaCode;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MemberManagementService implements MemberManagementUseCase {
  private static final Set<String> MANAGER_ROLES = Set.of("TEACHER", "REVIEWER");
  private static final Set<String> OWNER_ROLES = Set.of("ORG_MANAGER", "TEACHER", "REVIEWER");
  private final MembershipStore memberships;
  private final MembershipChangeStore changes;
  private final AccountStore accounts;
  private final RbacStore rbac;
  private final OrganizationStore organizations;
  private final TenantEntitlementUseCase entitlements;
  private final ClassroomCollaboratorUseCase collaborators;
  private final Clock clock;
  private final AuditTrailRecorder recorder;

  @Override
  @Transactional(readOnly = true)
  public List<MemberView> findAll(TenantContext tenant) {
    requirePermission(tenant, "MEMBERSHIP_READ");
    List<Membership> members = memberships.findAllByWorkspaceId(tenant.tenantId());
    Map<UUID, Account> directory =
        accountDirectory(members.stream().map(Membership::accountId).distinct().toList());
    return members.stream()
        .map(member -> MemberView.from(member, directory.get(member.accountId())))
        .toList();
  }

  @Override
  @Transactional
  public MemberView changeRole(ChangeMemberRoleCommand command) {
    TenantContext tenant = command.tenant();
    requirePermission(tenant, "MEMBERSHIP_MANAGE");
    // Acquire all owner locks in a consistent order before any target lock. Recheck the actor
    // after waiting, since a concurrent operation may have revoked their role or active status.
    memberships.lockSeats(tenant.tenantId());
    List<Membership> owners =
        memberships.lockActiveByWorkspaceIdAndRole(tenant.tenantId(), "ORG_OWNER");
    requirePermission(tenant, "MEMBERSHIP_MANAGE");
    Membership member = target(tenant, command.membershipId());
    if (command.role() == null) throw new MemberChangeNotAllowedException();
    requireManageable(tenant, member, command.role());
    if (member.status() != MembershipStatus.ACTIVE || member.role().equals(command.role()))
      throw new MemberStateConflictException();
    if (memberships.existsByAccountIdAndWorkspaceIdAndRole(
        member.accountId(), tenant.tenantId(), command.role()))
      throw new MemberAlreadyExistsException();
    protectOwner(member, owners);
    requireNewSeat(tenant, member.accountId(), command.role());
    MemberView result =
        persist(
            tenant,
            member,
            member.withRole(command.role()),
            MembershipChangeType.ROLE_CHANGED,
            command.reason());
    if (member.role().equals("TEACHER") && !command.role().equals("TEACHER")) {
      collaborators.revokeAllForMember(
          tenant.tenantId(),
          member.accountId(),
          tenant.accountId(),
          clock.instant().truncatedTo(ChronoUnit.MICROS));
    }
    return result;
  }

  @Override
  @Transactional
  public MemberView changeStatus(ChangeMemberStatusCommand command) {
    TenantContext tenant = command.tenant();
    requirePermission(tenant, "MEMBERSHIP_MANAGE");
    memberships.lockSeats(tenant.tenantId());
    List<Membership> owners =
        memberships.lockActiveByWorkspaceIdAndRole(tenant.tenantId(), "ORG_OWNER");
    requirePermission(tenant, "MEMBERSHIP_MANAGE");
    Membership member = target(tenant, command.membershipId());
    requireManageable(tenant, member, null);
    boolean suspend =
        member.status() == MembershipStatus.ACTIVE
            && command.status() == MembershipStatus.SUSPENDED;
    boolean reactivate =
        member.status() == MembershipStatus.SUSPENDED
            && command.status() == MembershipStatus.ACTIVE;
    if (!suspend && !reactivate) throw new MemberStateConflictException();
    if (suspend) protectOwner(member, owners);
    if (reactivate) requireNewSeat(tenant, member.accountId(), member.role());
    return persist(
        tenant,
        member,
        member.withStatus(command.status()),
        suspend ? MembershipChangeType.SUSPENDED : MembershipChangeType.REACTIVATED,
        command.reason());
  }

  @Override
  @Transactional(readOnly = true)
  public List<MembershipChangeView> history(TenantContext tenant, UUID membershipId) {
    requirePermission(tenant, "MEMBERSHIP_READ");
    if (memberships.findAllByWorkspaceId(tenant.tenantId()).stream()
        .noneMatch(member -> member.id().equals(membershipId))) throw new MemberNotFoundException();
    List<MembershipChange> history = changes.findByMembership(tenant.tenantId(), membershipId);
    Map<UUID, Account> directory =
        accountDirectory(
            history.stream().map(MembershipChange::actorAccountId).distinct().toList());
    return history.stream()
        .map(
            change ->
                MembershipChangeView.from(
                    change,
                    directory.containsKey(change.actorAccountId())
                        ? directory.get(change.actorAccountId()).email()
                        : null))
        .toList();
  }

  private void requireNewSeat(TenantContext tenant, UUID accountId, String role) {
    if (StaffSeatRoles.ALL.contains(role)
        && !memberships.hasActiveStaff(accountId, tenant.tenantId()))
      entitlements.requireCapacity(
          tenant.tenantId(),
          QuotaCode.TEACHER_SEATS,
          memberships.countActiveStaff(tenant.tenantId()));
  }

  private Map<UUID, Account> accountDirectory(List<UUID> ids) {
    return accounts.findAllById(ids).stream()
        .collect(Collectors.toMap(Account::id, Function.identity()));
  }

  private Membership target(TenantContext tenant, UUID id) {
    return memberships
        .findByIdAndWorkspaceIdForUpdate(id, tenant.tenantId())
        .orElseThrow(MemberNotFoundException::new);
  }

  private void requirePermission(TenantContext tenant, String permission) {
    organizations.findById(tenant.tenantId()).orElseThrow(OrganizationNotFoundException::new);
    if (!rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), permission))
      throw new MemberChangeNotAllowedException();
  }

  private void requireManageable(TenantContext tenant, Membership member, String newRole) {
    if (member.accountId().equals(tenant.accountId())) throw new MemberChangeNotAllowedException();
    boolean owner = memberships.hasActiveRole(tenant.accountId(), tenant.tenantId(), "ORG_OWNER");
    Set<String> allowed = owner ? OWNER_ROLES : MANAGER_ROLES;
    if (!(allowed.contains(member.role()) || (owner && member.role().equals("ORG_OWNER")))
        || (newRole != null && !allowed.contains(newRole)))
      throw new MemberChangeNotAllowedException();
  }

  private void protectOwner(Membership member, List<Membership> owners) {
    if (member.role().equals("ORG_OWNER") && owners.size() <= 1)
      throw new LastOwnerRequiredException();
  }

  private MemberView persist(
      TenantContext tenant,
      Membership before,
      Membership after,
      MembershipChangeType type,
      String reason) {
    if (reason == null || reason.isBlank() || reason.length() > 500)
      throw new MemberStateConflictException();
    Membership saved;
    try {
      saved = memberships.save(after);
    } catch (MembershipRoleConflictException exception) {
      throw new MemberAlreadyExistsException();
    }
    Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
    changes.append(
        new MembershipChange(
            UUID.randomUUID(),
            tenant.tenantId(),
            before.id(),
            before.accountId(),
            tenant.accountId(),
            type,
            before.role(),
            saved.role(),
            before.status(),
            saved.status(),
            reason.trim(),
            now));
    recorder.record(
        new RecordAuditCommand(
            AuditSource.MEMBERSHIP,
            type.name(),
            tenant.accountId(),
            tenant.tenantId(),
            "MEMBERSHIP",
            before.id().toString(),
            reason.trim(),
            Map.of("role", before.role(), "status", before.status().name()),
            Map.of("role", saved.role(), "status", saved.status().name()),
            now));
    return MemberView.from(
        saved, accounts.findById(saved.accountId()).orElseThrow(MemberNotFoundException::new));
  }
}
