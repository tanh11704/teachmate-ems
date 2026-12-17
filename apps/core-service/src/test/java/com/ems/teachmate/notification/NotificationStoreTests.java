package com.ems.teachmate.notification;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.notification.application.port.in.ResultNotices;
import com.ems.teachmate.notification.application.port.out.NotificationStore;
import com.ems.teachmate.notification.domain.ModerationLockEmail;
import com.ems.teachmate.notification.domain.Notice;
import com.ems.teachmate.notification.domain.Notice.DeliveryStatus;
import com.ems.teachmate.notification.domain.NotificationPreference;
import com.ems.teachmate.notification.domain.NotificationType;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(properties = "teachmate.notification.mail.enabled=false")
class NotificationStoreTests {
  @Autowired NotificationStore store;
  @Autowired ResultNotices resultNotices;
  @Autowired PlatformTransactionManager transactions;
  private final Instant now = Instant.parse("2026-11-27T00:00:00Z");

  private Notice notice(UUID event, UUID workspace, UUID student) {
    return new Notice(
        UUID.randomUUID(),
        event,
        workspace,
        student,
        UUID.randomUUID(),
        now,
        null,
        DeliveryStatus.PENDING,
        0);
  }

  @Test
  void resultNoticesDeduplicateAndNeverEnterTheEmailQueue() {
    UUID workspace = UUID.randomUUID(), assignment = UUID.randomUUID(), student = UUID.randomUUID();
    UUID hidden = UUID.randomUUID(), change = UUID.randomUUID();
    store.setPreference(
        student, new NotificationPreference(NotificationType.RESULT, true, true), now);
    store.setPreference(
        hidden, new NotificationPreference(NotificationType.RESULT, false, true), now);
    new TransactionTemplate(transactions)
        .executeWithoutResult(
            status -> {
              resultNotices.scoreRevised(workspace, student, assignment, change);
              resultNotices.scoreRevised(workspace, student, assignment, change);
              resultNotices.scoreRevised(workspace, hidden, assignment, change);
            });
    assertThat(store.inbox(student, 0, 20))
        .singleElement()
        .satisfies(
            notice -> {
              assertThat(notice.kind()).isEqualTo(NotificationType.RESULT);
              assertThat(notice.assignmentId()).isEqualTo(assignment);
              assertThat(notice.title()).isEqualTo("Điểm bài làm đã được cập nhật");
              assertThat(notice.emailStatus()).isEqualTo(DeliveryStatus.SKIPPED);
            });
    assertThat(store.inbox(hidden, 0, 20)).isEmpty();
    List<Notice> pending =
        new TransactionTemplate(transactions)
            .execute(status -> store.lockPending(Instant.now().plusSeconds(600), 100));
    assertThat(pending).noneMatch(notice -> notice.eventId().equals(change));
  }

  @Test
  void moderationWritesDeduplicateByRecipientAndLockDecision() {
    UUID event = UUID.randomUUID(), workspace = UUID.randomUUID(), recipient = UUID.randomUUID();
    for (int i = 0; i < 2; i++) {
      store.insert(
          new Notice(
              UUID.randomUUID(),
              event,
              workspace,
              recipient,
              null,
              now,
              null,
              DeliveryStatus.SKIPPED,
              0,
              NotificationType.MODERATION,
              "Tiêu đề mẫu",
              "Nội dung mẫu."));
      store.enqueueLockEmail(
          new ModerationLockEmail(event, recipient, now.plusSeconds(900), "test-correlation", 0),
          now);
    }
    assertThat(store.moderationInbox(recipient, 0, 20))
        .singleElement()
        .satisfies(
            item -> {
              assertThat(item.assignmentId()).isNull();
              assertThat(item.body()).isEqualTo("Nội dung mẫu.");
              assertThat(item.emailStatus()).isEqualTo(DeliveryStatus.SKIPPED);
            });
    List<ModerationLockEmail> pending =
        new TransactionTemplate(transactions)
            .execute(status -> store.lockPendingModerationEmails(now, 100));
    assertThat(pending).filteredOn(email -> event.equals(email.decisionId())).hasSize(1);
    assertThat(store.lockPending(now, 100)).noneMatch(item -> item.eventId().equals(event));
  }

  @Test
  void concurrentRedeliveryDeduplicatesPerEventRecipientAndPreservesReadStatus() throws Exception {
    UUID event = UUID.randomUUID(), workspace = UUID.randomUUID(), student = UUID.randomUUID();
    try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
      CountDownLatch start = new CountDownLatch(1);
      List<Future<?>> futures = new ArrayList<>();
      for (int i = 0; i < 2; i++)
        futures.add(
            pool.submit(
                () -> {
                  try {
                    start.await();
                  } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(exception);
                  }
                  new TransactionTemplate(transactions)
                      .executeWithoutResult(
                          status -> store.insert(notice(event, workspace, student)));
                }));
      start.countDown();
      for (Future<?> future : futures) future.get(10, TimeUnit.SECONDS);
    }
    List<Notice> inbox = store.inbox(student, 0, 20);
    assertThat(inbox).hasSize(1);
    UUID id = inbox.getFirst().id();
    store.markRead(student, id, now);
    store.insert(notice(event, workspace, student));
    assertThat(store.find(student, id).orElseThrow().readAt()).isEqualTo(now);
    UUID another = UUID.randomUUID();
    store.insert(notice(event, workspace, another));
    assertThat(store.inbox(another, 0, 20)).hasSize(1);
    assertThat(store.find(another, id)).isEmpty();
  }

  @Test
  void concurrentWorkersDoNotClaimSamePendingRow() throws Exception {
    UUID student = UUID.randomUUID();
    Notice notice = notice(UUID.randomUUID(), UUID.randomUUID(), student);
    store.insert(notice);
    CountDownLatch locked = new CountDownLatch(1), release = new CountDownLatch(1);
    try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
      Future<?> first =
          pool.submit(
              () ->
                  new TransactionTemplate(transactions)
                      .executeWithoutResult(
                          status -> {
                            assertThat(store.lockPending(now, 100))
                                .extracting(Notice::id)
                                .contains(notice.id());
                            locked.countDown();
                            try {
                              assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
                            } catch (InterruptedException exception) {
                              Thread.currentThread().interrupt();
                              throw new AssertionError(exception);
                            }
                          }));
      assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
      try {
        new TransactionTemplate(transactions)
            .executeWithoutResult(
                status ->
                    assertThat(store.lockPending(now, 100))
                        .extracting(Notice::id)
                        .doesNotContain(notice.id()));
      } finally {
        release.countDown();
      }
      first.get(10, TimeUnit.SECONDS);
    }
  }

  @Test
  void emailPreferenceDefaultsOffAndIsAccountOwned() {
    UUID student = UUID.randomUUID(), other = UUID.randomUUID();
    assertThat(store.emailOptIn(student)).isFalse();
    store.setEmailOptIn(student, true, now);
    assertThat(store.emailOptIn(student)).isTrue();
    assertThat(store.emailOptIn(other)).isFalse();
    assertThat(store.emailOptInFor(student, now.minusSeconds(1))).isFalse();
    assertThat(store.emailOptInFor(student, now.plusSeconds(1))).isTrue();
    Notice pending = notice(UUID.randomUUID(), UUID.randomUUID(), student);
    store.insert(pending);
    store.setEmailOptIn(student, false, now);
    assertThat(store.emailOptIn(student)).isFalse();
    assertThat(store.find(student, pending.id()).orElseThrow().emailStatus())
        .isEqualTo(DeliveryStatus.SKIPPED);
  }

  @Test
  void defaultsAreSafeAndTypesAndAccountsAreIndependent() {
    UUID account = UUID.randomUUID(), other = UUID.randomUUID();
    assertThat(store.preferences(account)).hasSize(4).allMatch(p -> p.inApp() && !p.email());
    store.setPreference(
        account,
        new com.ems.teachmate.notification.domain.NotificationPreference(
            com.ems.teachmate.notification.domain.NotificationType.RESULT, false, true),
        now);
    assertThat(store.emailOptIn(account)).isFalse();
    assertThat(store.preferences(other)).allMatch(p -> p.inApp() && !p.email());
    assertThat(store.preferences(account))
        .filteredOn(p -> p.type() == com.ems.teachmate.notification.domain.NotificationType.RESULT)
        .allMatch(p -> !p.inApp() && p.email());
  }

  @Test
  void inAppOptOutStillDeduplicatesAndEmailRemainsIndependent() {
    UUID account = UUID.randomUUID(), event = UUID.randomUUID(), workspace = UUID.randomUUID();
    store.setPreference(
        account,
        new com.ems.teachmate.notification.domain.NotificationPreference(
            com.ems.teachmate.notification.domain.NotificationType.ASSIGNMENT, false, true),
        now);
    Notice hidden = notice(event, workspace, account);
    store.insert(hidden);
    assertThat(store.inbox(account, 0, 20)).isEmpty();
    assertThat(store.find(account, hidden.id())).isPresent(); // email deep link stays available
    assertThat(store.emailOptInFor(account, now)).isTrue();
    store.setPreference(
        account,
        new com.ems.teachmate.notification.domain.NotificationPreference(
            com.ems.teachmate.notification.domain.NotificationType.ASSIGNMENT, true, true),
        now.plusSeconds(1));
    store.insert(notice(event, workspace, account));
    assertThat(store.inbox(account, 0, 20)).isEmpty(); // replay never backfills hidden notice
    store.insert(notice(UUID.randomUUID(), workspace, account));
    assertThat(store.inbox(account, 0, 20)).hasSize(1);
    assertThat(store.emailOptInFor(account, now))
        .isTrue(); // changing only in-app keeps email consent time
  }

  @Test
  void reOptInDoesNotReviveOldPendingOrBackfillEmail() {
    UUID account = UUID.randomUUID();
    store.setEmailOptIn(account, true, now.minusSeconds(1));
    Notice pending = notice(UUID.randomUUID(), UUID.randomUUID(), account);
    store.insert(pending);
    store.setEmailOptIn(account, false, now.plusSeconds(1));
    store.setEmailOptIn(account, true, now.plusSeconds(2));
    assertThat(store.emailOptInFor(account, now)).isFalse();
    assertThat(store.find(account, pending.id()).orElseThrow().emailStatus())
        .isEqualTo(DeliveryStatus.SKIPPED);
    assertThat(store.emailOptInFor(account, now.plusSeconds(3))).isTrue();
  }

  @Test
  void legacyEmailUpdatePreservesInAppChoiceAndConsentTime() {
    UUID account = UUID.randomUUID();
    store.setPreference(
        account,
        new com.ems.teachmate.notification.domain.NotificationPreference(
            com.ems.teachmate.notification.domain.NotificationType.ASSIGNMENT, false, true),
        now);
    store.setEmailOptIn(account, true, now.plusSeconds(60));
    assertThat(store.preferences(account))
        .filteredOn(
            p -> p.type() == com.ems.teachmate.notification.domain.NotificationType.ASSIGNMENT)
        .allMatch(p -> !p.inApp() && p.email());
    assertThat(store.emailOptInFor(account, now.plusSeconds(1))).isTrue();
  }
}
