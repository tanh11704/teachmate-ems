package com.ems.teachmate.guardian.application.service;

import com.ems.teachmate.classroom.application.port.in.StudentEnrollmentUseCase;
import com.ems.teachmate.guardian.application.command.*;
import com.ems.teachmate.guardian.application.port.in.GuardianInvitationUseCase;
import com.ems.teachmate.guardian.application.port.out.*;
import com.ems.teachmate.guardian.application.query.*;
import com.ems.teachmate.guardian.domain.exception.*;
import com.ems.teachmate.guardian.domain.model.*;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase.AccountSummary;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class GuardianInvitationService implements GuardianInvitationUseCase {
  private static final char[] CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
  private final GuardianInvitationStore invitations;
  private final GuardianLinkStore links;
  private final AccountLookupUseCase accounts;
  private final StudentEnrollmentUseCase enrollments;
  private final GuardianInvitationMailer mailer;
  private final Clock clock;
  private final GuardianRequestStore requests;
  private final SecureRandom random = new SecureRandom();

  @Value("${teachmate.guardian-links.ttl:P7D}")
  private Duration ttl;

  @Value("${teachmate.guardian-links.accept-base-url}")
  private String acceptBaseUrl;

  public IssuedGuardianInvitationView createForStudent(CreateStudentGuardianInvitationCommand c) {
    requireStudent(c.tenant());
    return issueOnce(
        c.tenant(),
        "student-invite",
        c.idempotencyKey(),
        hash(c.parentEmail().trim().toLowerCase(Locale.ROOT)),
        () ->
            create(
                c.tenant(), c.tenant().accountId(), null, c.parentEmail(), InitiatorType.STUDENT));
  }

  public IssuedGuardianInvitationView createForSchool(CreateSchoolGuardianInvitationCommand c) {
    requireSchool(c.tenant());
    UUID student =
        enrollments
            .currentStudentOfEnrollment(c.tenant(), c.classroomId(), c.enrollmentId())
            .orElseThrow(GuardianStudentNotFoundException::new);
    return issueOnce(
        c.tenant(),
        "school-invite",
        c.idempotencyKey(),
        hash(
            c.classroomId()
                + ":"
                + c.enrollmentId()
                + ":"
                + c.parentEmail().trim().toLowerCase(Locale.ROOT)),
        () -> create(c.tenant(), student, c.classroomId(), c.parentEmail(), InitiatorType.SCHOOL));
  }

  private IssuedGuardianInvitationView issueOnce(
      TenantContext t,
      String operation,
      String key,
      String requestHash,
      java.util.function.Supplier<IssuedGuardianInvitationView> action) {
    validateKey(key);
    Optional<GuardianRequestStore.Receipt> prior =
        requests.lockAndFind(t.accountId(), t.tenantId(), operation, key);
    if (prior.isPresent()) {
      if (!prior.get().requestHash().equals(requestHash))
        throw new GuardianIdempotencyConflictException();
      return prior.get().issued();
    }
    IssuedGuardianInvitationView result = action.get();
    requests.save(
        t.accountId(),
        t.tenantId(),
        operation,
        key,
        new GuardianRequestStore.Receipt(requestHash, result, null));
    return result;
  }

  private void validateKey(String key) {
    if (key == null || key.isBlank() || key.length() > 255)
      throw new GuardianInvalidRequestException();
  }

  private IssuedGuardianInvitationView create(
      TenantContext tenant,
      UUID studentId,
      UUID classroomId,
      String parentEmail,
      InitiatorType type) {
    String email = parentEmail.trim().toLowerCase(Locale.ROOT);
    AccountSummary student =
        accounts.activeAccount(studentId).orElseThrow(GuardianStudentNotFoundException::new);
    if (student.email().equalsIgnoreCase(email)) throw new GuardianActionNotAllowedException();
    invitations.lockStudent(studentId);
    List<GuardianLink> active =
        links.findAllByStudent(studentId).stream()
            .filter(l -> l.status() == GuardianLinkStatus.ACTIVE)
            .toList();
    Map<UUID, AccountSummary> parents =
        accounts.activeAccounts(active.stream().map(GuardianLink::parentAccountId).toList());
    if (parents.values().stream().anyMatch(p -> p.email().equalsIgnoreCase(email)))
      throw new GuardianLinkAlreadyActiveException();
    Instant now = clock.instant();
    invitations.revokePending(studentId, email, now);
    String token = randomToken();
    String code = randomCode();
    GuardianInvitation invitation =
        invitations.save(
            new GuardianInvitation(
                UUID.randomUUID(),
                studentId,
                email,
                type,
                tenant.accountId(),
                tenant.tenantId(),
                classroomId,
                hash(token),
                hash(normalizeCode(code)),
                GuardianInvitationStatus.PENDING,
                now.plus(ttl),
                now,
                null,
                null,
                null));
    // Only the recipient receives the secrets. A disabled/failed SMTP rolls back issuance.
    if (!mailer.send(
        email,
        student.displayName(),
        acceptBaseUrl + "?token=" + token,
        displayCode(code),
        invitation.expiresAt())) throw new GuardianMailUnavailableException();
    return new IssuedGuardianInvitationView(GuardianInvitationView.from(invitation, now), true);
  }

  @Transactional(readOnly = true)
  public List<GuardianInvitationView> listForStudent(TenantContext tenant) {
    requireStudent(tenant);
    return invitations.findAllByStudent(tenant.accountId()).stream()
        .map(i -> GuardianInvitationView.from(i, clock.instant()))
        .toList();
  }

  @Transactional(readOnly = true)
  public List<GuardianInvitationView> listForSchool(TenantContext tenant) {
    requireSchool(tenant);
    return invitations.findAllBySourceWorkspace(tenant.tenantId()).stream()
        .map(i -> GuardianInvitationView.from(i, clock.instant()))
        .toList();
  }

  public GuardianInvitationView revokePendingForStudent(TenantContext tenant, UUID id) {
    requireStudent(tenant);
    GuardianInvitation i =
        invitations
            .findByIdAndStudent(id, tenant.accountId())
            .orElseThrow(GuardianInvitationNotFoundException::new);
    invitations.lockStudent(i.studentAccountId());
    i =
        invitations
            .findByIdAndStudent(id, tenant.accountId())
            .orElseThrow(GuardianInvitationNotFoundException::new);
    return revoke(i);
  }

  public GuardianInvitationView revokePendingForSchool(TenantContext tenant, UUID id) {
    requireSchool(tenant);
    GuardianInvitation i =
        invitations
            .findByIdAndSourceWorkspace(id, tenant.tenantId())
            .orElseThrow(GuardianInvitationNotFoundException::new);
    invitations.lockStudent(i.studentAccountId());
    i =
        invitations
            .findByIdAndSourceWorkspace(id, tenant.tenantId())
            .orElseThrow(GuardianInvitationNotFoundException::new);
    return revoke(i);
  }

  private GuardianInvitationView revoke(GuardianInvitation invitation) {
    Instant now = clock.instant();
    return GuardianInvitationView.from(invitations.save(invitation.revoke(now)), now);
  }

  public LinkedChildView accept(AcceptGuardianInvitationCommand c) {
    TenantContext tenant = c.tenant();
    if (!accounts.hasActiveRoleAndPermission(
        tenant.accountId(), tenant.tenantId(), "PARENT", "CHILD_PROGRESS_READ"))
      throw new GuardianActionNotAllowedException();
    validateKey(c.idempotencyKey());
    String requestHash = hash(c.secret().trim());
    Optional<GuardianRequestStore.Receipt> prior =
        requests.lockAndFind(tenant.accountId(), tenant.tenantId(), "accept", c.idempotencyKey());
    if (prior.isPresent()) {
      GuardianRequestStore.Receipt receipt = prior.get();
      if (!receipt.requestHash().equals(requestHash))
        throw new GuardianIdempotencyConflictException();
      if (links
              .findActiveByParentAndStudent(tenant.accountId(), receipt.accepted().studentId())
              .filter(l -> l.id().equals(receipt.accepted().linkId()))
              .isEmpty()
          || accounts.activeAccount(receipt.accepted().studentId()).isEmpty())
        throw new GuardianLinkNotFoundException();
      return receipt.accepted();
    }
    String tokenHash = hash(c.secret().trim());
    String codeHash = hash(normalizeCode(c.secret()));
    GuardianInvitation initial =
        invitations
            .findBySecretHashes(tokenHash, codeHash)
            .orElseThrow(GuardianInvitationNotFoundException::new);
    invitations.lockStudent(initial.studentAccountId());
    GuardianInvitation invitation =
        invitations
            .findBySecretHashesForUpdate(tokenHash, codeHash)
            .orElseThrow(GuardianInvitationNotFoundException::new);
    Instant now = clock.instant();
    if (invitation.expiredAt(now)) throw new GuardianInvitationExpiredException();
    if (invitation.status() != GuardianInvitationStatus.PENDING)
      throw new GuardianInvitationUnavailableException();
    AccountSummary parent =
        accounts
            .activeAccount(tenant.accountId())
            .orElseThrow(GuardianActionNotAllowedException::new);
    if (!parent.email().equalsIgnoreCase(invitation.parentEmail()))
      throw new GuardianInvitationEmailMismatchException();
    if (parent.id().equals(invitation.studentAccountId()))
      throw new GuardianActionNotAllowedException();
    AccountSummary student =
        accounts
            .activeAccount(invitation.studentAccountId())
            .orElseThrow(GuardianInvitationUnavailableException::new);
    Optional<GuardianLink> existing = links.findActiveByParentAndStudent(parent.id(), student.id());
    GuardianLink link;
    if (existing.isPresent()) link = existing.get();
    else {
      GuardianLink candidate =
          GuardianLink.activate(parent.id(), student.id(), invitation.id(), now);
      // ON CONFLICT DO NOTHING avoids poisoning the transaction on a concurrent duplicate.
      if (links.insertActive(candidate)) link = candidate;
      else
        link =
            links
                .findActiveByParentAndStudent(parent.id(), student.id())
                .orElseThrow(GuardianLinkAlreadyActiveException::new);
    }
    invitations.save(invitation.accept(now, parent.id()));
    LinkedChildView result =
        new LinkedChildView(link.id(), student.id(), student.displayName(), link.linkedAt());
    requests.save(
        tenant.accountId(),
        tenant.tenantId(),
        "accept",
        c.idempotencyKey(),
        new GuardianRequestStore.Receipt(requestHash, null, result));
    return result;
  }

  private void requireStudent(TenantContext t) {
    if (!accounts.hasActiveRoleAndPermission(
        t.accountId(), t.tenantId(), "STUDENT", "GUARDIAN_LINK_REQUEST"))
      throw new GuardianActionNotAllowedException();
  }

  private void requireSchool(TenantContext t) {
    if (!accounts.isOrganizationWorkspace(t.tenantId())
        || !(accounts.hasActiveRoleAndPermission(
                t.accountId(), t.tenantId(), "ORG_OWNER", "GUARDIAN_LINK_SCHOOL_INVITE")
            || accounts.hasActiveRoleAndPermission(
                t.accountId(), t.tenantId(), "ORG_MANAGER", "GUARDIAN_LINK_SCHOOL_INVITE")))
      throw new GuardianActionNotAllowedException();
  }

  private String randomToken() {
    byte[] bytes = new byte[32];
    random.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  private String randomCode() {
    StringBuilder b = new StringBuilder(8);
    for (int i = 0; i < 8; i++) b.append(CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)]);
    return b.toString();
  }

  private String displayCode(String code) {
    return code.substring(0, 4) + "-" + code.substring(4);
  }

  private String normalizeCode(String secret) {
    return secret.trim().replace("-", "").replace(" ", "").toUpperCase(Locale.ROOT);
  }

  private String hash(String value) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException exception) {
      throw new AssertionError("SHA-256 unavailable", exception);
    }
  }
}
