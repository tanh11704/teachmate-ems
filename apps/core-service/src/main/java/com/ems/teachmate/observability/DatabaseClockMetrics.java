package com.ems.teachmate.observability;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "management.otlp.metrics.export.enabled", havingValue = "true")
class DatabaseClockMetrics implements MeterBinder {
  private final Clock clock;
  private final JdbcTemplate jdbc;
  private volatile double offsetSeconds = Double.NaN;

  @Override
  public void bindTo(MeterRegistry registry) {
    Gauge.builder("teachmate.clock.database.offset", this, metrics -> metrics.offsetSeconds)
        .description("Estimated PostgreSQL clock minus this replica's clock")
        .baseUnit("seconds")
        .register(registry);
  }

  @Scheduled(initialDelayString = "PT1M", fixedDelayString = "PT1M")
  void sample() {
    Instant before = clock.instant();
    try {
      OffsetDateTime database =
          jdbc.queryForObject("SELECT clock_timestamp()", OffsetDateTime.class);
      Instant after = clock.instant();
      if (database == null || after.isBefore(before)) {
        offsetSeconds = Double.NaN;
        return;
      }
      Instant midpoint = before.plus(Duration.between(before, after).dividedBy(2));
      Duration offset = Duration.between(midpoint, database.toInstant());
      offsetSeconds = offset.getSeconds() + offset.getNano() / 1_000_000_000.0;
    } catch (DataAccessException unavailable) {
      offsetSeconds = Double.NaN;
    }
  }
}
