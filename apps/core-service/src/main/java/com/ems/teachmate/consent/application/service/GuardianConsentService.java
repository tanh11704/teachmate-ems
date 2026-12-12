package com.ems.teachmate.consent.application.service;

import static com.ems.teachmate.consent.domain.exception.ConsentException.Error.*;
import static com.ems.teachmate.consent.domain.exception.ConsentException.validation;

import com.ems.teachmate.consent.application.port.in.GuardianConsentUseCase;
import com.ems.teachmate.consent.application.port.out.*;
import com.ems.teachmate.consent.application.port.out.ConsentRequestStore.Receipt;
import com.ems.teachmate.consent.application.port.out.ConsentStore.Action;
import com.ems.teachmate.consent.application.service.ProcessingEligibilityService.StudentPolicy;
import com.ems.teachmate.consent.domain.exception.ConsentException;
import com.ems.teachmate.consent.domain.model.*;
import com.ems.teachmate.guardian.application.port.in.GuardianAccessUseCase;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
class GuardianConsentService implements GuardianConsentUseCase {
  private static final String MANAGE = "CHILD_CONSENT_MANAGE";
  private static final String STUDENT_ACCESS = "GUARDIAN_LINK_REQUEST";
  private final AccountLookupUseCase accounts;
  private final GuardianAccessUseCase links;
  private final ProcessingEligibilityService eligibility;
  private final PolicyStore policies;
  private final ConsentStore consents;
  private final AgeDeclarationStore ages;
  private final ConsentRequestStore requests;
  private final ConsentAudit audit;
  private final Clock clock;

  @Transactional(readOnly = true)
  public CurrentPolicy currentPolicy(TenantContext tenant, UUID linkedStudentId) {
    UUID studentId = linkedStudentId;
    if (studentId == null) {
      requireRole(tenant, "STUDENT", STUDENT_ACCESS);
      studentId = tenant.accountId();
    } else {
      requireLink(tenant, studentId);
    }
    return new CurrentPolicy(
        eligibility.isEnforcementActive(),
        policyView(eligibility.studentPolicy(studentId, clock.instant()).policy()));
  }

  @Transactional(readOnly = true)
  public StudentView student(TenantContext tenant) {
    requireRole(tenant, "STUDENT", STUDENT_ACCESS);
    return studentView(tenant.accountId(), eligibility.isEnforcementActive(), clock.instant());
  }

  public StudentView declareAgeGroup(TenantContext tenant, UUID policyId, String ageGroupCode) {
    requireRole(tenant, "STUDENT", STUDENT_ACCESS);
    if (!eligibility.isEnforcementActive()) throw policyUnavailable();
    UUID studentId = tenant.accountId();
    consents.lockStudent(studentId);
    Instant now = clock.instant();
    StudentPolicy facts = eligibility.studentPolicy(studentId, now);
    ProcessingPolicy policy = requirePolicy(facts, policyId);
    if (policy.ageGroups().stream().noneMatch(group -> group.code().equals(ageGroupCode)))
      throw validation("/ageGroupCode", "Vui lòng chọn nhóm tuổi trong chính sách hiện hành.");
    if (!ageGroupCode.equals(facts.ageGroupCode()))
      ages.append(studentId, policy.id(), ageGroupCode, now);
    return studentView(studentId, true, now);
  }

  @Transactional(readOnly = true)
  public ChildView child(TenantContext tenant, UUID studentId) {
    requireLink(tenant, studentId);
    Instant now = clock.instant();
    ProcessingPolicy policy = eligibility.studentPolicy(studentId, now).policy();
    String displayName =
        accounts
            .activeAccount(studentId)
            .orElseThrow(GuardianConsentService::notFound)
            .displayName();
    return new ChildView(
        studentId,
        displayName,
        eligibility.isEnforcementActive(),
        policyView(policy),
        views(consents.forGuardian(studentId, tenant.accountId()), policy, now, true));
  }

  public List<GrantView> grant(
      TenantContext tenant,
      UUID studentId,
      UUID policyId,
      List<ProcessingPurpose> purposes,
      boolean relationshipAssertion,
      String key) {
    requireRole(tenant, "PARENT", MANAGE);
    if (key == null || key.isBlank() || key.length() > 255)
      throw new ConsentException(INVALID_REQUEST, "Mã yêu cầu không hợp lệ.");
    if (!relationshipAssertion)
      throw validation("/relationshipAssertion", "Vui lòng xác nhận quan hệ giám hộ.");
    if (purposes == null
        || purposes.isEmpty()
        || purposes.stream().anyMatch(Objects::isNull)
        || new HashSet<>(purposes).size() != purposes.size())
      throw validation("/purposes", "Vui lòng chọn từng mục đích cần xác nhận.");
    List<ProcessingPurpose> selected = purposes.stream().sorted().toList();
    String hash = hash(studentId + ":" + policyId + ":" + selected);
    requests.lockGrantKey(tenant, key);
    consents.lockStudent(studentId);
    UUID linkId = requireLink(tenant, studentId);
    UUID guardian = tenant.accountId();
    Instant emailVerified =
        accounts
            .emailVerifiedAt(guardian)
            .orElseThrow(
                () ->
                    new ConsentException(FORBIDDEN, "Vui lòng xác minh email của người giám hộ."));
    Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
    ProcessingPolicy current = eligibility.studentPolicy(studentId, now).policy();
    Optional<Receipt> replay = requests.findGrant(tenant, key);
    if (replay.isPresent()) {
      Receipt receipt = replay.get();
      if (!receipt.payloadHash().equals(hash))
        throw new ConsentException(
            IDEMPOTENCY_KEY_REUSED, "Mã yêu cầu đã được dùng với dữ liệu khác.");
      return views(
          consents.forBatch(studentId, guardian, receipt.responseId()).stream()
              .sorted(Comparator.comparing(GuardianConsent::purpose))
              .toList(),
          current,
          now,
          true);
    }
    if (current == null || !current.id().equals(policyId)) throw policyUnavailable();
    UUID batch = UUID.randomUUID();
    List<GuardianConsent> granted = new ArrayList<>();
    for (ProcessingPurpose purpose : selected) {
      ProcessingPolicy.PurposeRule rule =
          current
              .rule(purpose)
              .filter(candidate -> candidate.basis() == ProcessingPolicy.Basis.CONSENT)
              .orElseThrow(
                  () ->
                      validation("/purposes", "Mục đích không có trong phạm vi đồng ý hiện hành."));
      if (consents.hasDispute(studentId, guardian, purpose)) throw conflict();
      consents.markElapsed(studentId, guardian, current.id(), purpose, now);
      Instant expires =
          rule.consentTtlDays() == null ? null : now.plus(rule.consentTtlDays(), ChronoUnit.DAYS);
      GuardianConsent consent =
          new GuardianConsent(
              UUID.randomUUID(),
              batch,
              studentId,
              guardian,
              linkId,
              current.id(),
              purpose,
              GuardianConsent.Status.ACTIVE,
              now,
              expires,
              null,
              null,
              emailVerified,
              RELATIONSHIP_ASSERTION);
      if (!consents.insert(consent)) throw conflict();
      record(tenant, consent, Action.GRANTED, null, now);
      granted.add(consent);
    }
    requests.saveGrant(tenant, key, new Receipt(hash, batch));
    return views(granted, current, now, true);
  }

  public GrantView withdraw(TenantContext tenant, UUID id, String reason) {
    requireRole(tenant, "PARENT", MANAGE);
    return transition(tenant, id, reason, Action.WITHDRAWN);
  }

  public GrantView dispute(TenantContext tenant, UUID id, String reason) {
    if (reason == null || reason.isBlank())
      throw validation("/reason", "Vui lòng cung cấp lý do tranh chấp.");
    return transition(tenant, id, reason, Action.DISPUTED);
  }

  private GrantView transition(TenantContext tenant, UUID id, String reason, Action action) {
    if (reason != null && reason.length() > 500)
      throw validation("/reason", "Lý do không được vượt quá 500 ký tự.");
    UUID actor = tenant.accountId();
    GuardianConsent initial =
        consents.forParty(id, actor).orElseThrow(GuardianConsentService::notFound);
    boolean guardian = initial.guardianId().equals(actor);
    if (guardian) requireRole(tenant, "PARENT", MANAGE);
    else {
      if (action != Action.DISPUTED) throw notFound();
      requireRole(tenant, "STUDENT", STUDENT_ACCESS);
    }
    consents.lockStudent(initial.studentId());
    GuardianConsent current =
        consents.forParty(id, actor).orElseThrow(GuardianConsentService::notFound);
    Instant now = clock.instant();
    GuardianConsent updated =
        action == Action.WITHDRAWN ? current.withdraw(now) : current.dispute(now);
    consents.update(updated);
    record(tenant, updated, action, reason, now);
    return grantView(
        updated, eligibility.studentPolicy(updated.studentId(), now).policy(), now, guardian);
  }

  private void record(
      TenantContext tenant, GuardianConsent consent, Action action, String reason, Instant now) {
    consents.appendEvent(consent.id(), tenant.accountId(), action, reason, now);
    audit.record(
        tenant,
        "GUARDIAN_CONSENT_" + action.name(),
        "GUARDIAN_CONSENT",
        consent.id(),
        Map.of(
            "studentId",
            consent.studentId(),
            "guardianId",
            consent.guardianId(),
            "policyId",
            consent.policyId(),
            "guardianLinkId",
            consent.guardianLinkId()),
        now);
  }

  private StudentView studentView(UUID studentId, boolean active, Instant now) {
    StudentPolicy facts = eligibility.studentPolicy(studentId, now);
    ProcessingPolicy policy = facts.policy();
    List<ProcessingPurpose> purposes =
        policy == null
            ? List.of(ProcessingPurpose.CORE_ASSESSMENT)
            : policy.purposes().stream().map(ProcessingPolicy.PurposeRule::purpose).toList();
    return new StudentView(
        active,
        policyView(policy),
        facts.ageGroupCode(),
        eligibility.decisions(studentId, facts, null, purposes, now),
        views(consents.forStudent(studentId), policy, now, false));
  }

  private List<GrantView> views(
      List<GuardianConsent> grants, ProcessingPolicy policy, Instant now, boolean includeEvidence) {
    return grants.stream().map(grant -> grantView(grant, policy, now, includeEvidence)).toList();
  }

  private GrantView grantView(
      GuardianConsent grant, ProcessingPolicy policy, Instant now, boolean includeEvidence) {
    boolean current = policy != null && policy.id().equals(grant.policyId());
    ProcessingPolicy issuedUnder = current ? policy : policies.find(grant.policyId()).orElseThrow();
    return new GrantView(
        grant.id(),
        grant.studentId(),
        grant.guardianId(),
        grant.guardianLinkId(),
        grant.policyId(),
        issuedUnder.jurisdiction(),
        issuedUnder.version(),
        grant.purpose(),
        grant.statusAt(now),
        current,
        grant.grantedAt(),
        grant.expiresAt(),
        grant.withdrawnAt(),
        grant.disputedAt(),
        includeEvidence ? grant.guardianEmailVerifiedAt() : null,
        grant.relationshipAssertion());
  }

  private static PolicyView policyView(ProcessingPolicy policy) {
    return policy == null
        ? null
        : new PolicyView(
            policy.id(),
            policy.jurisdiction(),
            policy.version(),
            policy.effectiveFrom(),
            policy.effectiveTo(),
            policy.ageGroups(),
            policy.purposes(),
            RELATIONSHIP_ASSERTION);
  }

  private UUID requireLink(TenantContext tenant, UUID studentId) {
    requireRole(tenant, "PARENT", MANAGE);
    if (tenant.accountId().equals(studentId) || !links.canReadStudent(tenant, studentId))
      throw notFound();
    return links
        .activeLinkId(tenant.accountId(), studentId)
        .orElseThrow(GuardianConsentService::notFound);
  }

  private void requireRole(TenantContext tenant, String role, String permission) {
    if (!accounts.hasActiveRoleAndPermission(
        tenant.accountId(), tenant.tenantId(), role, permission))
      throw new ConsentException(FORBIDDEN, "Bạn không có quyền quản lý đồng ý xử lý dữ liệu.");
  }

  private static ProcessingPolicy requirePolicy(StudentPolicy facts, UUID policyId) {
    if (facts.policy() == null || !facts.policy().id().equals(policyId)) throw policyUnavailable();
    return facts.policy();
  }

  private static ConsentException notFound() {
    return new ConsentException(CONSENT_NOT_FOUND, "Không tìm thấy học sinh hoặc hồ sơ đồng ý.");
  }

  private static ConsentException policyUnavailable() {
    return new ConsentException(
        CONSENT_POLICY_UNAVAILABLE,
        "Chính sách hiện hành chưa khả dụng hoặc đã thay đổi. Vui lòng tải lại.");
  }

  private static ConsentException conflict() {
    return new ConsentException(
        CONSENT_STATE_CONFLICT, "Mục đích này đã có đồng ý đang hiệu lực hoặc đang tranh chấp.");
  }

  private static String hash(String value) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new AssertionError("SHA-256 unavailable", e);
    }
  }
}
