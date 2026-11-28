package com.ems.teachmate.notification;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.notification.application.port.out.NotificationStore;
import com.ems.teachmate.notification.domain.Notice;
import com.ems.teachmate.notification.domain.Notice.DeliveryStatus;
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
}
