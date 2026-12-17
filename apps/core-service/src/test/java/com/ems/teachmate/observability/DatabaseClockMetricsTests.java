package com.ems.teachmate.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;

class DatabaseClockMetricsTests {
  @Test
  void reportsOffsetAgainstSampleMidpointAndClearsItWhenDatabaseIsUnavailable() {
    Instant start = Instant.parse("2026-12-04T10:00:00Z");
    Clock clock = mock(Clock.class);
    when(clock.instant()).thenReturn(start, start.plusMillis(20));
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    when(jdbc.queryForObject("SELECT clock_timestamp()", OffsetDateTime.class))
        .thenReturn(start.plusMillis(135).atOffset(ZoneOffset.UTC))
        .thenThrow(new DataAccessResourceFailureException("Database unavailable"));
    DatabaseClockMetrics metrics = new DatabaseClockMetrics(clock, jdbc);
    SimpleMeterRegistry registry = new SimpleMeterRegistry();
    metrics.bindTo(registry);
    Gauge gauge = registry.get("teachmate.clock.database.offset").gauge();
    metrics.sample();
    assertThat(gauge.value()).isEqualTo(0.125);
    metrics.sample();
    assertThat(gauge.value()).isNaN();
  }
}
