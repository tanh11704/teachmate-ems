package com.ems.teachmate.notification.application.service;

import com.ems.teachmate.assessment.application.port.in.*;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.notification.application.exception.*;
import com.ems.teachmate.notification.application.port.in.*;
import com.ems.teachmate.notification.application.port.out.NotificationStore;
import com.ems.teachmate.notification.domain.Notice;
import com.ems.teachmate.notification.domain.Notice.DeliveryStatus;
import com.ems.teachmate.notification.domain.NotificationType;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class NotificationService implements Notifications, AssignmentNotificationConsumer {
  private final NotificationStore store;
  private final AssignmentNotificationSource source;
  private final AssignmentEligibility eligibility;
  private final AccountLookupUseCase accounts;
  private final Clock clock;

  @Transactional
  public void consume(
      UUID eventId,
      UUID workspaceId,
      UUID assessmentId,
      UUID assignmentId,
      UUID assignedBy,
      String correlationId) {
    AssignmentNotificationSource.Snapshot snapshot =
        source.load(
            new TenantContext(workspaceId, assignedBy, correlationId), assessmentId, assignmentId);
    for (UUID student : snapshot.studentIds()) {
      store.insert(
          new Notice(
              UUID.randomUUID(),
              eventId,
              workspaceId,
              student,
              assignmentId,
              snapshot.assignedAt(),
              null,
              store.emailOptInFor(student, snapshot.assignedAt())
                  ? DeliveryStatus.PENDING
                  : DeliveryStatus.SKIPPED,
              0));
    }
  }

  @Transactional(readOnly = true)
  public Inbox inbox(TenantContext tenant, int page, int size) {
    authorize(tenant);
    validatePage(page, size);
    // Account-owned inbox: source workspaces may differ from the student's login workspace.
    // The fixed template contains no assignment metadata; detail access checks live eligibility.
    return page(store.inbox(tenant.accountId(), page, size), page, size);
  }

  @Transactional(readOnly = true)
  public Item detail(TenantContext tenant, UUID id) {
    return item(owned(tenant, id));
  }

  @Transactional
  public Item markRead(TenantContext tenant, UUID id) {
    Notice notice = owned(tenant, id);
    return markOwnedRead(tenant.accountId(), notice.id());
  }

  @Override
  @Transactional(readOnly = true)
  public Inbox moderationInbox(UUID accountId, int page, int size) {
    requireActiveAccount(accountId);
    validatePage(page, size);
    return page(store.moderationInbox(accountId, page, size), page, size);
  }

  @Override
  @Transactional(readOnly = true)
  public Item moderationNotice(UUID accountId, UUID id) {
    return item(ownedModeration(accountId, id));
  }

  @Override
  @Transactional
  public Item markModerationNoticeRead(UUID accountId, UUID id) {
    return markOwnedRead(accountId, ownedModeration(accountId, id).id());
  }

  @Transactional(readOnly = true)
  public EmailPreference preference(TenantContext tenant) {
    authorize(tenant);
    return new EmailPreference(store.emailOptIn(tenant.accountId()));
  }

  @Transactional
  public EmailPreference preference(TenantContext tenant, boolean enabled) {
    authorize(tenant);
    store.setEmailOptIn(tenant.accountId(), enabled, clock.instant());
    return new EmailPreference(enabled);
  }

  private Notice owned(TenantContext tenant, UUID id) {
    authorize(tenant);
    Notice notice = findOwned(tenant.accountId(), id);
    if (notice.kind() == NotificationType.MODERATION) return notice;
    AssignmentEligibility.Eligibility access =
        eligibility.check(tenant.accountId(), notice.assignmentId(), clock.instant());
    if (!access.eligible() || !notice.workspaceId().equals(access.workspaceId()))
      throw new NotificationRejectedException(false);
    return notice;
  }

  private Notice ownedModeration(UUID accountId, UUID id) {
    requireActiveAccount(accountId);
    Notice notice = findOwned(accountId, id);
    if (notice.kind() != NotificationType.MODERATION)
      throw new NotificationRejectedException(false);
    return notice;
  }

  private Notice findOwned(UUID accountId, UUID id) {
    return store.find(accountId, id).orElseThrow(() -> new NotificationRejectedException(false));
  }

  private Item markOwnedRead(UUID accountId, UUID id) {
    store.markRead(accountId, id, clock.instant());
    return item(findOwned(accountId, id));
  }

  private void requireActiveAccount(UUID accountId) {
    if (accounts.activeAccount(accountId).isEmpty()) throw new NotificationRejectedException(true);
  }

  private void authorize(TenantContext tenant) {
    requireActiveAccount(tenant.accountId());
    if (!accounts.hasActiveRoleAndPermission(
        tenant.accountId(), tenant.tenantId(), "STUDENT", "OWN_PROGRESS_READ"))
      throw new NotificationRejectedException(true);
  }

  private static void validatePage(int page, int size) {
    if (page < 0) throw new NotificationInvalidException("page");
    if (size < 1 || size > 100) throw new NotificationInvalidException("size");
  }

  private static Inbox page(List<Notice> rows, int page, int size) {
    return new Inbox(
        rows.stream().limit(size).map(NotificationService::item).toList(),
        page,
        size,
        rows.size() > size);
  }

  private static Item item(Notice n) {
    return new Item(
        n.id(),
        n.title(),
        n.body(),
        n.createdAt(),
        n.readAt(),
        n.emailStatus().name(),
        n.attempts(),
        n.kind());
  }
}
