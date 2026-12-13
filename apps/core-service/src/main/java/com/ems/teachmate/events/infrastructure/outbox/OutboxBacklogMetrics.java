package com.ems.teachmate.events.infrastructure.outbox;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class OutboxBacklogMetrics implements MeterBinder {
  private static final Backlog UNAVAILABLE = new Backlog(Double.NaN, Double.NaN);

  private final JdbcTemplate jdbc;
  private volatile Backlog backlog = UNAVAILABLE;

  @Override
  public void bindTo(MeterRegistry registry) {
    Gauge.builder("teachmate.events.outbox.pending", this, metrics -> metrics.backlog.count())
        .description("Outbox events awaiting publication or dead-letter delivery")
        .register(registry);
    Gauge.builder(
            "teachmate.events.outbox.oldest.pending.age", this, metrics -> metrics.backlog.age())
        .description("Age of the oldest undelivered outbox event")
        .baseUnit("seconds")
        .register(registry);
  }

  @Scheduled(
      initialDelayString = "${teachmate.events.outbox.metrics-delay:PT30S}",
      fixedDelayString = "${teachmate.events.outbox.metrics-delay:PT30S}")
  void sample() {
    try {
      backlog =
          jdbc.queryForObject(
              """
              SELECT count(*) AS pending,
                     greatest(0, extract(epoch FROM now() - min(created_at))) AS age_seconds
              FROM platform.domain_event_outbox
              WHERE status IN ('PENDING', 'FAILED')
              """,
              (row, index) -> new Backlog(row.getLong("pending"), row.getDouble("age_seconds")));
    } catch (DataAccessException unavailable) {
      backlog = UNAVAILABLE;
    }
  }

  private record Backlog(double count, double age) {}
}
