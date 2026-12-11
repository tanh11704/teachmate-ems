package com.ems.teachmate.notification;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.assessment.application.port.in.*;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.notification.application.exception.*;
import com.ems.teachmate.notification.application.port.in.Notifications;
import com.ems.teachmate.notification.application.port.out.NotificationStore;
import com.ems.teachmate.notification.application.service.*;
import com.ems.teachmate.notification.domain.Notice;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class NotificationServiceTests {
  private final NotificationStore store = mock(NotificationStore.class);
  private final AssignmentNotificationSource source = mock(AssignmentNotificationSource.class);
  private final AssignmentEligibility eligibility = mock(AssignmentEligibility.class);
  private final AccountLookupUseCase accounts = mock(AccountLookupUseCase.class);
  private final Instant now = Instant.parse("2026-11-27T00:00:00Z");
  private final UUID workspace = UUID.randomUUID(),
      student = UUID.randomUUID(),
      id = UUID.randomUUID(),
      assignment = UUID.randomUUID();
  private final TenantContext tenant = new TenantContext(UUID.randomUUID(), student, "test");
  private final NotificationService service =
      new NotificationService(
          store, source, eligibility, accounts, Clock.fixed(now, ZoneOffset.UTC));

  private Notice notice() {
    return new Notice(
        id,
        UUID.randomUUID(),
        workspace,
        student,
        assignment,
        now,
        null,
        Notice.DeliveryStatus.SKIPPED,
        0);
  }

  private void authorize() {
    when(accounts.activeAccount(student))
        .thenReturn(
            Optional.of(
                new AccountLookupUseCase.AccountSummary(student, "test@example.invalid", "Test")));
    when(accounts.hasActiveRoleAndPermission(
            student, tenant.tenantId(), "STUDENT", "OWN_PROGRESS_READ"))
        .thenReturn(true);
  }

  @Test
  void snapshotsOnlyOriginalRecipientsAndDefaultsEmailOff() {
    UUID event = UUID.randomUUID(), assessment = UUID.randomUUID(), teacher = UUID.randomUUID();
    when(source.load(new TenantContext(workspace, teacher, "test"), assessment, assignment))
        .thenReturn(new AssignmentNotificationSource.Snapshot(assignment, now, List.of(student)));
    service.consume(event, workspace, assessment, assignment, teacher, "test");
    ArgumentCaptor<Notice> captor = ArgumentCaptor.forClass(Notice.class);
    verify(store).insert(captor.capture());
    assertThat(captor.getValue().recipientId()).isEqualTo(student);
    assertThat(captor.getValue().eventId()).isEqualTo(event);
    assertThat(captor.getValue().emailStatus()).isEqualTo(Notice.DeliveryStatus.SKIPPED);
  }

  @Test
  void detailCannotReadAnotherAccountOrAnotherSourceTenant() {
    authorize();
    when(store.find(student, id)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.detail(tenant, id))
        .isInstanceOf(NotificationRejectedException.class);
    when(store.find(student, id)).thenReturn(Optional.of(notice()));
    when(eligibility.check(student, assignment, now))
        .thenReturn(
            new AssignmentEligibility.Eligibility(
                AssignmentEligibility.Reason.ELIGIBLE,
                UUID.randomUUID(),
                UUID.randomUUID(),
                now,
                now,
                AssignmentEligibility.Window.OPEN));
    assertThatThrownBy(() -> service.detail(tenant, id))
        .isInstanceOf(NotificationRejectedException.class);
    verify(store, never()).markRead(any(), any(), any());
  }

  @Test
  void revokedMembershipDeniesEvenEmptyInboxAndPreferences() {
    assertThatThrownBy(() -> service.inbox(tenant, 0, 20))
        .isInstanceOf(NotificationRejectedException.class);
    assertThatThrownBy(() -> service.preference(tenant, true))
        .isInstanceOf(NotificationRejectedException.class);
    verifyNoInteractions(store);
  }

  @Test
  void inaccessibleAssignmentDoesNotMarkRead() {
    authorize();
    when(store.find(student, id)).thenReturn(Optional.of(notice()));
    when(eligibility.check(student, assignment, now))
        .thenReturn(
            new AssignmentEligibility.Eligibility(
                AssignmentEligibility.Reason.ENROLLMENT_INACTIVE, null, null, null, null, null));
    assertThatThrownBy(() -> service.markRead(tenant, id))
        .isInstanceOf(NotificationRejectedException.class);
    verify(store, never()).markRead(any(), any(), any());
  }

  @Test
  void accountInboxUsesOnlySafeFixedTemplateAndBoundedPagination() {
    authorize();
    when(store.inbox(student, 0, 1)).thenReturn(List.of(notice(), notice()));
    Notifications.Inbox inbox = service.inbox(tenant, 0, 1);
    assertThat(inbox.items()).hasSize(1);
    assertThat(inbox.hasNext()).isTrue();
    assertThat(inbox.items().getFirst().body()).isEqualTo(Notice.BODY);
    assertThat(inbox.items().getFirst().title()).isEqualTo(Notice.TITLE);
  }

  @Test
  void rejectsInvalidPaginationBeforeQueryingStorage() {
    authorize();
    assertThatThrownBy(() -> service.inbox(tenant, -1, 20))
        .isInstanceOf(NotificationInvalidException.class);
    assertThatThrownBy(() -> service.inbox(tenant, 0, 101))
        .isInstanceOf(NotificationInvalidException.class);
    verifyNoInteractions(store);
  }

  @Test
  void optedInAtAssignmentTimeQueuesEmailWithoutCallingMail() {
    UUID event = UUID.randomUUID(), assessment = UUID.randomUUID(), teacher = UUID.randomUUID();
    when(source.load(new TenantContext(workspace, teacher, "test"), assessment, assignment))
        .thenReturn(new AssignmentNotificationSource.Snapshot(assignment, now, List.of(student)));
    when(store.emailOptInFor(student, now)).thenReturn(true);
    service.consume(event, workspace, assessment, assignment, teacher, "test");
    ArgumentCaptor<Notice> capture = ArgumentCaptor.forClass(Notice.class);
    verify(store).insert(capture.capture());
    assertThat(capture.getValue().emailStatus()).isEqualTo(Notice.DeliveryStatus.PENDING);
  }
}
