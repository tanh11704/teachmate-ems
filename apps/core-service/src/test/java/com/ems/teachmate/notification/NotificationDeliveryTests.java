package com.ems.teachmate.notification;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.assessment.application.port.in.AssignmentEligibility;
import com.ems.teachmate.identity.application.port.in.NotificationContactLookup;
import com.ems.teachmate.notification.application.port.out.*;
import com.ems.teachmate.notification.application.service.NotificationDeliveryService;
import com.ems.teachmate.notification.domain.ModerationLockEmail;
import com.ems.teachmate.notification.domain.Notice;
import com.ems.teachmate.notification.domain.Notice.DeliveryStatus;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class NotificationDeliveryTests {
  private final NotificationStore store = mock(NotificationStore.class);
  private final NotificationContactLookup contacts = mock(NotificationContactLookup.class);
  private final AssignmentEligibility eligibility = mock(AssignmentEligibility.class);
  private final NotificationMailer mailer = mock(NotificationMailer.class);
  private final Instant now = Instant.parse("2026-11-27T00:00:00Z");
  private final Notice notice =
      new Notice(
          UUID.randomUUID(),
          UUID.randomUUID(),
          UUID.randomUUID(),
          UUID.randomUUID(),
          UUID.randomUUID(),
          now,
          null,
          DeliveryStatus.PENDING,
          0);
  private final NotificationDeliveryService delivery =
      new NotificationDeliveryService(
          store, contacts, eligibility, mailer, Clock.fixed(now, ZoneOffset.UTC));

  private void pending() {
    when(store.lockPending(now, 20)).thenReturn(List.of(notice));
    when(store.emailOptInFor(notice.recipientId(), notice.createdAt())).thenReturn(true);
    when(contacts.verifiedEmail(notice.recipientId()))
        .thenReturn(Optional.of("test@example.invalid"));
    when(eligibility.check(notice.recipientId(), notice.assignmentId(), now))
        .thenReturn(
            new AssignmentEligibility.Eligibility(
                AssignmentEligibility.Reason.ELIGIBLE,
                notice.workspaceId(),
                UUID.randomUUID(),
                now,
                now,
                AssignmentEligibility.Window.OPEN));
  }

  @Test
  void lockDeliverySkipsMissingVerifiedMailboxWithoutCheckingAssignment() {
    ModerationLockEmail request =
        new ModerationLockEmail(UUID.randomUUID(), UUID.randomUUID(), now, "test", 0);
    when(store.lockPendingModerationEmails(now, 20)).thenReturn(List.of(request));
    delivery.deliverModerationLocks(20, 5);
    verify(store).moderationEmailDelivery(request, DeliveryStatus.SKIPPED, 0, now);
    verifyNoInteractions(mailer, eligibility);
  }

  @Test
  void smtpFailureIsContainedAndSchedulesRetryWithoutLeakingException() {
    pending();
    doThrow(new NotificationMailDeliveryException()).when(mailer).send(anyString(), any());
    assertThatCode(() -> delivery.deliver(20, 5)).doesNotThrowAnyException();
    verify(store).delivery(notice, DeliveryStatus.PENDING, 1, now.plusSeconds(30));
  }

  @Test
  void finalAttemptIsFailedAndSuccessIsSent() {
    pending();
    delivery.deliver(20, 5);
    verify(store).delivery(notice, DeliveryStatus.SENT, 1, now);
    doThrow(new NotificationMailDeliveryException()).when(mailer).send(anyString(), any());
    delivery.deliver(20, 1);
    verify(store).delivery(notice, DeliveryStatus.FAILED, 1, now.plusSeconds(30));
  }

  @Test
  void optOutBeforeWorkerRunsCancelsPendingEmail() {
    pending();
    when(store.emailOptInFor(notice.recipientId(), notice.createdAt())).thenReturn(false);
    delivery.deliver(20, 5);
    verifyNoInteractions(mailer);
    verify(store).delivery(notice, DeliveryStatus.SKIPPED, 0, now);
  }

  @Test
  void unverifiedMailboxAndCrossTenantEligibilityNeverSend() {
    pending();
    when(contacts.verifiedEmail(notice.recipientId())).thenReturn(Optional.empty());
    delivery.deliver(20, 5);
    verifyNoInteractions(mailer);
    when(contacts.verifiedEmail(notice.recipientId()))
        .thenReturn(Optional.of("test@example.invalid"));
    when(eligibility.check(notice.recipientId(), notice.assignmentId(), now))
        .thenReturn(
            new AssignmentEligibility.Eligibility(
                AssignmentEligibility.Reason.ELIGIBLE,
                UUID.randomUUID(),
                UUID.randomUUID(),
                now,
                now,
                AssignmentEligibility.Window.OPEN));
    delivery.deliver(20, 5);
    verifyNoInteractions(mailer);
  }

  @Test
  void retryRechecksConsentAfterSmtpFailure() {
    pending();
    doThrow(new NotificationMailDeliveryException()).when(mailer).send(anyString(), any());
    delivery.deliver(20, 5);
    clearInvocations(mailer);
    when(store.emailOptInFor(notice.recipientId(), notice.createdAt())).thenReturn(false);
    delivery.deliver(20, 5);
    verifyNoInteractions(mailer);
    verify(store).delivery(notice, DeliveryStatus.SKIPPED, 0, now);
  }
}
