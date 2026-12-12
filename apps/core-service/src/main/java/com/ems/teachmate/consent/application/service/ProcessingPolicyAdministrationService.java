package com.ems.teachmate.consent.application.service;

import static com.ems.teachmate.consent.domain.exception.ConsentException.Error.*;
import static com.ems.teachmate.consent.domain.exception.ConsentException.validation;

import com.ems.teachmate.consent.application.port.in.ProcessingPolicyAdministrationUseCase;
import com.ems.teachmate.consent.application.port.out.PolicyStore;
import com.ems.teachmate.consent.domain.exception.ConsentException;
import com.ems.teachmate.consent.domain.model.ProcessingPolicy;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
class ProcessingPolicyAdministrationService implements ProcessingPolicyAdministrationUseCase {
  private final PolicyStore policies;
  private final AccountLookupUseCase accounts;
  private final ConsentAudit audit;
  private final Clock clock;

  public ProcessingPolicy create(TenantContext actor, Draft request) {
    requireAdmin(actor);
    ProcessingPolicy draft = draft(UUID.randomUUID(), actor.accountId(), request);
    policies.lockJurisdiction(draft.jurisdiction());
    if (!policies.insert(draft)) throw conflict();
    audit.record(
        actor,
        "CONSENT_POLICY_CREATED",
        "PROCESSING_POLICY",
        draft.id(),
        Map.of("createdBy", draft.createdBy()),
        clock.instant());
    return draft;
  }

  public ProcessingPolicy update(TenantContext actor, UUID id, Draft request) {
    requireAdmin(actor);
    ProcessingPolicy original = lockDraft(id);
    ProcessingPolicy draft = draft(id, original.createdBy(), request);
    if (!original.jurisdiction().equals(draft.jurisdiction())
        || original.version() != draft.version()) throw conflict();
    policies.updateDraft(draft);
    audit.record(
        actor, "CONSENT_POLICY_DRAFT_UPDATED", "PROCESSING_POLICY", id, Map.of(), clock.instant());
    return draft;
  }

  public void delete(TenantContext actor, UUID id) {
    requireAdmin(actor);
    lockDraft(id);
    policies.deleteDraft(id);
    audit.record(
        actor, "CONSENT_POLICY_DRAFT_DELETED", "PROCESSING_POLICY", id, Map.of(), clock.instant());
  }

  public ProcessingPolicy publish(TenantContext actor, UUID id, String approvalReference) {
    requireAdmin(actor);
    if (approvalReference == null
        || approvalReference.isBlank()
        || approvalReference.length() > 200)
      throw validation("/approvalReference", "Vui lòng cung cấp mã phê duyệt tối đa 200 ký tự.");
    ProcessingPolicy draft = lockDraft(id);
    if (policies.hasPublishedVersionAtLeast(draft.jurisdiction(), draft.version()))
      throw conflict();
    Instant now = clock.instant();
    String reference = approvalReference.strip();
    policies.publish(draft, reference, actor.accountId(), now);
    audit.record(
        actor,
        "CONSENT_POLICY_PUBLISHED",
        "PROCESSING_POLICY",
        id,
        Map.of(
            "createdBy",
            draft.createdBy(),
            "publishedBy",
            actor.accountId(),
            "approvalReference",
            reference),
        now);
    return find(id);
  }

  private ProcessingPolicy lockDraft(UUID id) {
    policies.lockJurisdiction(find(id).jurisdiction());
    ProcessingPolicy policy = find(id);
    if (policy.status() != ProcessingPolicy.Status.DRAFT) throw conflict();
    return policy;
  }

  private ProcessingPolicy find(UUID id) {
    return policies
        .find(id)
        .orElseThrow(
            () ->
                new ConsentException(
                    CONSENT_NOT_FOUND, "Không tìm thấy chính sách xử lý dữ liệu."));
  }

  private ProcessingPolicy draft(UUID id, UUID creator, Draft request) {
    return new ProcessingPolicy(
        id,
        request.jurisdiction(),
        request.version(),
        ProcessingPolicy.Status.DRAFT,
        request.effectiveFrom(),
        request.effectiveTo(),
        null,
        request.ageGroups(),
        request.purposes(),
        creator,
        null,
        null);
  }

  private void requireAdmin(TenantContext actor) {
    if (!accounts.hasActiveRoleAndPermission(
            actor.accountId(), actor.tenantId(), "SYSTEM_ADMIN", "CONSENT_POLICY_MANAGE")
        || !accounts.hasEffectivePermission(actor.accountId(), actor.tenantId(), "SYSTEM_MANAGE"))
      throw new ConsentException(FORBIDDEN, "Bạn không có quyền quản lý chính sách xử lý dữ liệu.");
  }

  private static ConsentException conflict() {
    return new ConsentException(
        CONSENT_STATE_CONFLICT, "Phiên bản chính sách đã tồn tại hoặc không còn có thể thay đổi.");
  }
}
