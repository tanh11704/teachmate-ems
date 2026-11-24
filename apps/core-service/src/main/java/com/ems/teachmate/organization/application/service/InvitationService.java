package com.ems.teachmate.organization.application.service;

import com.ems.teachmate.events.DomainEventEnvelope;
import com.ems.teachmate.events.application.port.out.DomainEventPublisher;
import com.ems.teachmate.identity.application.port.out.AccountStore;
import com.ems.teachmate.identity.application.port.out.MembershipStore;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.identity.domain.model.Account;
import com.ems.teachmate.identity.domain.model.Membership;
import com.ems.teachmate.identity.domain.model.StaffSeatRoles;
import com.ems.teachmate.organization.application.command.CreateInvitationCommand;
import com.ems.teachmate.organization.application.port.in.InvitationUseCase;
import com.ems.teachmate.organization.application.port.out.InvitationMailer;
import com.ems.teachmate.organization.application.port.out.InvitationStore;
import com.ems.teachmate.organization.application.port.out.OrganizationStore;
import com.ems.teachmate.organization.application.query.InvitationView;
import com.ems.teachmate.organization.application.query.IssuedInvitationView;
import com.ems.teachmate.organization.domain.exception.InvitationEmailMismatchException;
import com.ems.teachmate.organization.domain.exception.InvitationExpiredException;
import com.ems.teachmate.organization.domain.exception.InvitationNotFoundException;
import com.ems.teachmate.organization.domain.exception.InvitationRoleNotAllowedException;
import com.ems.teachmate.organization.domain.exception.InvitationUnavailableException;
import com.ems.teachmate.organization.domain.exception.MemberAlreadyExistsException;
import com.ems.teachmate.organization.domain.exception.OrganizationNotFoundException;
import com.ems.teachmate.organization.domain.model.Invitation;
import com.ems.teachmate.organization.domain.model.InvitationStatus;
import com.ems.teachmate.organization.domain.model.Organization;
import com.ems.teachmate.subscription.application.port.in.TenantEntitlementUseCase;
import com.ems.teachmate.subscription.domain.model.QuotaCode;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class InvitationService implements InvitationUseCase {
  private static final char[] CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
  private static final Set<String> MANAGER_ROLES = Set.of("TEACHER", "REVIEWER");
  private static final Set<String> OWNER_ROLES = Set.of("ORG_MANAGER", "TEACHER", "REVIEWER");

  private final InvitationStore invitations;
  private final InvitationMailer mailer;
  private final OrganizationStore organizations;
  private final AccountStore accounts;
  private final MembershipStore memberships;
  private final RbacStore rbac;
  private final DomainEventPublisher events;
  private final TenantEntitlementUseCase entitlements;
  private final SecureRandom random = new SecureRandom();

  @Value("${teachmate.invitations.ttl:P7D}")
  private Duration ttl;

  @Value("${teachmate.invitations.accept-base-url}")
  private String acceptBaseUrl;

  @Override
  @Transactional
  public IssuedInvitationView create(CreateInvitationCommand command) {
    TenantContext tenant = command.tenant();
    requireManager(tenant);
    String role = command.role().trim().toUpperCase(Locale.ROOT);
    requireAllowedRole(tenant, role);
    String email = command.email().trim().toLowerCase(Locale.ROOT);
    accounts
        .findByEmail(email)
        .filter(account -> memberships.hasActiveRole(account.id(), tenant.tenantId(), role))
        .ifPresent(
            account -> {
              throw new MemberAlreadyExistsException();
            });

    Instant now = Instant.now(Clock.systemUTC());
    invitations.revokePending(tenant.tenantId(), email, role, now);
    String token = randomToken();
    String code = randomCode();
    Invitation invitation =
        invitations.save(
            new Invitation(
                UUID.randomUUID(),
                tenant.tenantId(),
                email,
                role,
                tenant.accountId(),
                hash(token),
                hash(normalizeCode(code)),
                InvitationStatus.PENDING,
                now.plus(ttl),
                now,
                null,
                null));
    Organization organization =
        organizations.findById(tenant.tenantId()).orElseThrow(OrganizationNotFoundException::new);
    String acceptUrl = acceptBaseUrl + "?token=" + token;
    boolean delivered =
        mailer.send(
            email, organization.name(), role, acceptUrl, displayCode(code), invitation.expiresAt());
    return new IssuedInvitationView(
        InvitationView.from(invitation, now), displayCode(code), acceptUrl, delivered);
  }

  @Override
  @Transactional(readOnly = true)
  public List<InvitationView> findAll(TenantContext tenant) {
    requireManager(tenant);
    Instant now = Instant.now(Clock.systemUTC());
    return invitations.findAllByWorkspaceId(tenant.tenantId()).stream()
        .map(invitation -> InvitationView.from(invitation, now))
        .toList();
  }

  @Override
  @Transactional
  public InvitationView revoke(TenantContext tenant, UUID invitationId) {
    requireManager(tenant);
    Invitation invitation =
        invitations
            .findByIdAndWorkspaceId(invitationId, tenant.tenantId())
            .orElseThrow(InvitationNotFoundException::new);
    if (invitation.status() != InvitationStatus.PENDING) throw new InvitationUnavailableException();
    Instant now = Instant.now(Clock.systemUTC());
    return InvitationView.from(invitations.save(invitation.revoke(now)), now);
  }

  @Override
  @Transactional
  public InvitationView accept(UUID accountId, String secret, String correlationId) {
    Instant now = Instant.now(Clock.systemUTC());
    Invitation invitation =
        invitations
            .findBySecretHashesForUpdate(hash(secret.trim()), hash(normalizeCode(secret)))
            .orElseThrow(InvitationNotFoundException::new);
    if (invitation.expiredAt(now)) throw new InvitationExpiredException();
    if (invitation.status() != InvitationStatus.PENDING) throw new InvitationUnavailableException();
    Account account = accounts.findById(accountId).orElseThrow(InvitationNotFoundException::new);
    if (!account.email().equalsIgnoreCase(invitation.email()))
      throw new InvitationEmailMismatchException();

    if (StaffSeatRoles.ALL.contains(invitation.role())) {
      memberships.lockSeats(invitation.workspaceId());
      if (!memberships.hasActiveStaff(accountId, invitation.workspaceId()))
        entitlements.requireCapacity(
            invitation.workspaceId(),
            QuotaCode.TEACHER_SEATS,
            memberships.countActiveStaff(invitation.workspaceId()));
    }
    Membership membership =
        memberships.activate(
            account.id(),
            invitation.workspaceId(),
            invitation.role(),
            Instant.now(Clock.systemUTC()));
    Invitation accepted = invitations.save(invitation.accept(now));
    events.publish(
        new DomainEventEnvelope(
            UUID.randomUUID(),
            "membership.created",
            1,
            invitation.workspaceId(),
            membership.id(),
            now,
            now,
            correlationId,
            null,
            "core-service",
            Map.of(
                "tenantId", invitation.workspaceId().toString(),
                "userId", account.id().toString(),
                "role", invitation.role())));
    return InvitationView.from(accepted, now);
  }

  private void requireManager(TenantContext tenant) {
    if (!rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "MEMBERSHIP_MANAGE"))
      throw new InvitationRoleNotAllowedException();
  }

  private void requireAllowedRole(TenantContext tenant, String role) {
    boolean owner = memberships.hasActiveRole(tenant.accountId(), tenant.tenantId(), "ORG_OWNER");
    Set<String> allowed = owner ? OWNER_ROLES : MANAGER_ROLES;
    if (!allowed.contains(role) || !rbac.existsRole(role))
      throw new InvitationRoleNotAllowedException();
  }

  private String randomToken() {
    byte[] bytes = new byte[32];
    random.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  private String randomCode() {
    StringBuilder code = new StringBuilder(8);
    for (int index = 0; index < 8; index++)
      code.append(CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)]);
    return code.toString();
  }

  private String displayCode(String code) {
    return code.substring(0, 4) + "-" + code.substring(4);
  }

  private String normalizeCode(String secret) {
    return secret.trim().replace("-", "").toUpperCase(Locale.ROOT);
  }

  private String hash(String value) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException("SHA-256 không khả dụng", exception);
    }
  }
}
