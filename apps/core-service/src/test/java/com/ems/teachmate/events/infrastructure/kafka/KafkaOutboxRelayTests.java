package com.ems.teachmate.events.infrastructure.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.ems.teachmate.events.infrastructure.outbox.DomainEventOutboxRelay;
import com.ems.teachmate.events.infrastructure.outbox.DomainEventOutboxRelay.BatchOutcome;
import com.ems.teachmate.events.infrastructure.outbox.DomainEventOutboxRelay.EventDeliveryException;
import com.ems.teachmate.events.infrastructure.outbox.DomainEventOutboxRelay.EventSender;
import com.ems.teachmate.events.infrastructure.outbox.DomainEventOutboxRelay.PendingEvent;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.binder.MeterBinder;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.errors.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

class KafkaOutboxRelayTests {
  private final DomainEventOutboxRelay outbox = mock(DomainEventOutboxRelay.class);
  private final Clock clock = mock(Clock.class);
  private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
  private final KafkaOutboxRelay relay =
      new KafkaOutboxRelay(outbox, kafka, "dlt", 50, 3, Duration.ofSeconds(12), clock);

  static Stream<Throwable> brokerErrors() {
    return wrapped(
        List.of(
            new java.util.concurrent.TimeoutException(),
            new TimeoutException("timeout"),
            new NetworkException("network"),
            new NotEnoughReplicasException("replicas"),
            new AuthenticationException("auth"),
            new AuthorizationException("authorization"),
            new InterruptedException("interrupted")));
  }

  static Stream<Throwable> eventErrors() {
    return wrapped(
        List.of(
            new RecordTooLargeException("large"),
            new SerializationException("serialize"),
            new InvalidTopicException("topic"),
            new IllegalArgumentException("unknown")));
  }

  private static Stream<Throwable> wrapped(List<Throwable> errors) {
    return errors.stream()
        .flatMap(
            error ->
                Stream.of(
                    error,
                    new ExecutionException(error),
                    new KafkaException(new ExecutionException(error))));
  }

  @ParameterizedTest
  @MethodSource("brokerErrors")
  void classifiesBrokerErrorsThroughWrappers(Throwable error) {
    assertThat(KafkaOutboxRelay.isBrokerUnavailable(error)).isTrue();
  }

  @ParameterizedTest
  @MethodSource("eventErrors")
  void classifiesEventErrorsThroughWrappers(Throwable error) {
    assertThat(KafkaOutboxRelay.isBrokerUnavailable(error)).isFalse();
  }

  @Test
  void pausesExponentiallyUntilSixtySecondsAndResetsAfterSuccess() {
    Instant now = Instant.parse("2026-11-16T00:00:00Z");
    when(outbox.publishBatch(eq(50), eq(3), any(), any()))
        .thenReturn(new BatchOutcome(0, 0, 1, true));
    int calls = 0;
    for (int delay : new int[] {2, 4, 8, 16, 32, 60, 60}) {
      when(clock.instant()).thenReturn(now);
      relay.publishPending();
      calls++;
      when(clock.instant()).thenReturn(now.plusSeconds(delay).minusMillis(1));
      relay.publishPending();
      verify(outbox, times(calls)).publishBatch(eq(50), eq(3), any(), any());
      now = now.plusSeconds(delay);
    }
    when(clock.instant()).thenReturn(now);
    when(outbox.publishBatch(eq(50), eq(3), any(), any()))
        .thenReturn(new BatchOutcome(1, 0, 0, false));
    relay.publishPending();
    when(outbox.publishBatch(eq(50), eq(3), any(), any()))
        .thenReturn(new BatchOutcome(0, 0, 1, true));
    relay.publishPending();
    when(clock.instant()).thenReturn(now.plusSeconds(2));
    relay.publishPending();
    verify(outbox, times(calls + 3)).publishBatch(eq(50), eq(3), any(), any());
  }

  @Test
  void reportsDegradedAndRecoveredOnceAndKeepsStateOnAnEmptyBatch() {
    Instant now = Instant.EPOCH;
    when(outbox.publishBatch(eq(50), eq(3), any(), any()))
        .thenReturn(
            new BatchOutcome(0, 0, 1, true),
            new BatchOutcome(1, 0, 1, true),
            new BatchOutcome(0, 0, 0, false),
            new BatchOutcome(1, 0, 0, false),
            new BatchOutcome(1, 0, 0, false));

    SimpleMeterRegistry meters = new SimpleMeterRegistry();
    assertThat(relay).isInstanceOfSatisfying(MeterBinder.class, binder -> binder.bindTo(meters));
    Gauge degraded = meters.get("teachmate.events.publisher.degraded").gauge();
    Logger logger = (Logger) LoggerFactory.getLogger(KafkaOutboxRelay.class);
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    logger.addAppender(appender);
    try {
      assertThat(degraded.value()).isZero();
      when(clock.instant()).thenReturn(now);
      relay.publishPending();
      assertThat(degraded.value()).isEqualTo(1);
      when(clock.instant()).thenReturn(now.plusSeconds(2));
      relay.publishPending();
      assertThat(degraded.value()).isEqualTo(1);
      when(clock.instant()).thenReturn(now.plusSeconds(4));
      relay.publishPending();
      assertThat(degraded.value()).isEqualTo(1);
      relay.publishPending();
      assertThat(degraded.value()).isZero();
      relay.publishPending();
    } finally {
      logger.detachAppender(appender);
      appender.stop();
    }

    String testThread = Thread.currentThread().getName();
    assertThat(appender.list)
        .filteredOn(event -> testThread.equals(event.getThreadName()))
        .extracting(ILoggingEvent::getLevel, ILoggingEvent::getFormattedMessage)
        .containsExactly(
            tuple(Level.WARN, "Domain event publisher degraded; events remain in outbox"),
            tuple(Level.INFO, "Domain event publisher recovered"));
  }

  @Test
  void wrapsSynchronousKafkaFailureAsBrokerUnavailable() {
    when(clock.instant()).thenReturn(Instant.EPOCH);
    when(kafka.send(any(org.apache.kafka.clients.producer.ProducerRecord.class)))
        .thenThrow(new KafkaException(new TimeoutException("offline")));
    assertSenderFailure(true);
    relay.publishPending();
  }

  @Test
  void restoresInterruptFlagAndWrapsAsyncFailure() throws Exception {
    when(clock.instant()).thenReturn(Instant.EPOCH);
    CompletableFuture<SendResult<String, String>> future = mock(CompletableFuture.class);
    when(kafka.send(any(org.apache.kafka.clients.producer.ProducerRecord.class)))
        .thenReturn(future);
    when(future.get(12000, TimeUnit.MILLISECONDS))
        .thenThrow(new InterruptedException("interrupted"));
    assertSenderFailure(true);
    try {
      relay.publishPending();
      assertThat(Thread.currentThread().isInterrupted()).isTrue();
    } finally {
      Thread.interrupted();
    }
    verify(future).get(12000, TimeUnit.MILLISECONDS);
  }

  private void assertSenderFailure(boolean unavailable) {
    doAnswer(
            invocation -> {
              EventSender sender = invocation.getArgument(2);
              UUID tenant = UUID.randomUUID();
              PendingEvent event =
                  new PendingEvent(
                      UUID.randomUUID(),
                      "main",
                      tenant.toString(),
                      "test",
                      tenant,
                      UUID.randomUUID(),
                      "{}",
                      null,
                      0,
                      null);
              assertThatThrownBy(() -> sender.send(event, false))
                  .isInstanceOfSatisfying(
                      EventDeliveryException.class,
                      error -> assertThat(error.brokerUnavailable()).isEqualTo(unavailable));
              return new BatchOutcome(0, 0, 1, unavailable);
            })
        .when(outbox)
        .publishBatch(eq(50), eq(3), any(), any());
  }
}
