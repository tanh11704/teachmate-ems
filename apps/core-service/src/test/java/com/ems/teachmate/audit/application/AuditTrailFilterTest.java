package com.ems.teachmate.audit.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.audit.application.exception.InvalidAuditQueryException;
import com.ems.teachmate.audit.application.query.AuditTimelineCursor;
import com.ems.teachmate.audit.application.query.AuditTrailFilter;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AuditTrailFilterTest {
  private static final Instant NOW = Instant.parse("2026-11-26T12:00:00Z");

  @Test
  void requiresAKeyEvenWithActorAndNormalizesBlankKeys() {
    UUID tenant = UUID.randomUUID();
    UUID actor = UUID.randomUUID();
    invalid("filter", () -> AuditTrailFilter.of(" ", "", null, actor, null, null, NOW));
    AuditTrailFilter filter = AuditTrailFilter.of(" ", "", tenant, actor, null, null, NOW);
    assertThat(filter)
        .isEqualTo(
            new AuditTrailFilter(null, null, tenant, actor, NOW.minus(Duration.ofDays(7)), NOW));
  }

  @Test
  void validatesExactCorrelationAndTargetKeys() {
    invalid("correlationId", () -> filter("unsafe id", null, null, null));
    invalid("correlationId", () -> filter("a".repeat(129), null, null, null));
    invalid("targetId", () -> filter(null, "a".repeat(65), null, null));
    invalid("targetId", () -> filter(null, "a b", null, null));
    assertThat(filter("a".repeat(128), "b".repeat(64), null, null).targetId()).hasSize(64);
  }

  @Test
  void defaultsStartRelativeToExplicitEndAndLimitsRange() {
    Instant end = NOW.minusSeconds(60);
    assertThat(filter("ref", null, null, end).from()).isEqualTo(end.minus(Duration.ofDays(7)));
    invalid("from", () -> filter("ref", null, end, end));
    invalid("from", () -> filter("ref", null, NOW, end));
    Instant oldest = NOW.minus(Duration.ofDays(90));
    assertThat(filter("ref", null, oldest, null).from()).isEqualTo(oldest);
    invalid("to", () -> filter("ref", null, oldest.minus(1, ChronoUnit.MICROS), NOW));
  }

  @Test
  void cursorRequiresBothParts() {
    assertThatThrownBy(() -> new AuditTimelineCursor(null, UUID.randomUUID()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new AuditTimelineCursor(NOW, null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void canonicalizesUuidTargetsAndPreservesBusinessKeys() {
    String uuid = "A0B00000-0000-4000-8000-000000000001";
    assertThat(filter(null, uuid, null, null).targetId())
        .isEqualTo("a0b00000-0000-4000-8000-000000000001");
    assertThat(filter(null, "ORG_MANAGER", null, null).targetId()).isEqualTo("ORG_MANAGER");
  }

  @Test
  void explainsValidationFailuresInVietnamese() {
    assertThatThrownBy(() -> filter(null, null, null, null))
        .hasMessage("Hãy nhập mã truy vết, mã đối tượng hoặc tenant để tra cứu.");
    assertThatThrownBy(() -> filter("invalid id", null, null, null))
        .hasMessage("Mã truy vết không hợp lệ.");
    assertThatThrownBy(() -> filter("ref", null, NOW.minus(Duration.ofDays(91)), NOW))
        .hasMessage("Khoảng thời gian tra cứu tối đa 90 ngày.");
  }

  private AuditTrailFilter filter(String correlation, String target, Instant from, Instant to) {
    return AuditTrailFilter.of(correlation, target, null, null, from, to, NOW);
  }

  private void invalid(String field, Runnable action) {
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(
            InvalidAuditQueryException.class, e -> assertThat(e.field()).isEqualTo(field));
  }
}
