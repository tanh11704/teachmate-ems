package com.ems.teachmate.subscription.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.subscription.domain.exception.InvalidSubscriptionDataException;
import com.ems.teachmate.subscription.domain.model.BillingCycle;
import com.ems.teachmate.subscription.domain.model.StudentEnrollmentSpan;
import com.ems.teachmate.subscription.domain.service.ActiveStudentRule;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ActiveStudentRuleTest {
  private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
  private static final UUID STUDENT = UUID.randomUUID();
  private static final Instant FROM = Instant.parse("2026-10-31T17:00:00Z");
  private static final Instant TO = Instant.parse("2026-11-30T17:00:00Z");

  @Test
  void respectsVietnamMonthBoundariesAndLeapYear() {
    BillingCycle november = new BillingCycle(YearMonth.of(2026, 11));
    assertThat(november.startsAt(ZONE)).isEqualTo(FROM);
    assertThat(november.endsAt(ZONE)).isEqualTo(TO);
    assertThat(BillingCycle.of(TO.minusNanos(1000), ZONE)).isEqualTo(november);
    assertThat(BillingCycle.of(TO, ZONE).month()).isEqualTo(YearMonth.of(2026, 12));
    assertThat(november.isClosedAt(TO.minusNanos(1000), ZONE)).isFalse();
    assertThat(november.isClosedAt(TO, ZONE)).isTrue();
    assertThat(november.isClosedAt(TO.plusSeconds(1), ZONE)).isTrue();
    assertThat(new BillingCycle(YearMonth.of(2024, 2)).endsAt(ZONE))
        .isEqualTo(Instant.parse("2024-02-29T17:00:00Z"));
    assertThat(new BillingCycle(YearMonth.of(2026, 1)).previous().month())
        .isEqualTo(YearMonth.of(2025, 12));
    assertThatThrownBy(() -> new BillingCycle(null))
        .isInstanceOf(InvalidSubscriptionDataException.class)
        .hasFieldOrPropertyWithValue("field", "month");
  }

  @ParameterizedTest
  @CsvSource(
      value = {
        "86340,null,true,86340",
        "86400,null,false,86400",
        "null,null,false,null",
        "172800,86340,true,86340",
        "null,-1,true,-1",
        "86400,172800,false,86400",
        "null,86400,false,86400"
      },
      nullValues = "null")
  void appliesExemptionToEarliestEnd(Long ended, Long archived, boolean exempt, Long effective) {
    StudentEnrollmentSpan span = new StudentEnrollmentSpan(STUDENT, FROM, at(ended), at(archived));
    assertThat(span.effectiveEnd()).isEqualTo(at(effective));
    assertThat(span.isExempt()).isEqualTo(exempt);
  }

  @ParameterizedTest
  @CsvSource(
      value = {
        "2026-10-01T00:00:00Z,null,true",
        "2026-11-30T16:00:00Z,2026-12-02T00:00:00Z,true",
        "2026-10-01T00:00:00Z,2026-10-31T17:00:00Z,false",
        "2026-11-30T17:00:00Z,null,false"
      },
      nullValues = "null")
  void countsOnlyNonExemptOverlappingSpans(String started, String ended, boolean counted) {
    StudentEnrollmentSpan span =
        new StudentEnrollmentSpan(
            STUDENT, Instant.parse(started), ended == null ? null : Instant.parse(ended), null);
    assertThat(span.overlaps(FROM, TO)).isEqualTo(counted);
    assertThat(ActiveStudentRule.countedStudents(FROM, TO, List.of(span)))
        .isEqualTo(counted ? Set.of(STUDENT) : Set.of());
  }

  @ParameterizedTest
  @CsvSource({"172800,259200", "172800,86400", "86340,259200"})
  void deduplicatesReenrollmentClassTransfersAndMixedExemption(long firstEnd, long nextStart) {
    Set<UUID> counted =
        ActiveStudentRule.countedStudents(
            FROM,
            TO,
            List.of(
                new StudentEnrollmentSpan(STUDENT, FROM, at(firstEnd), null),
                new StudentEnrollmentSpan(STUDENT, at(nextStart), null, null)));
    assertThat(counted).containsExactly(STUDENT);
    assertThatThrownBy(() -> counted.add(UUID.randomUUID()))
        .isInstanceOf(UnsupportedOperationException.class);
    assertThat(ActiveStudentRule.countedStudents(FROM, TO, List.of())).isEmpty();
  }

  @Test
  void validatesSpanIdentityAndNormalizesAllTimes() {
    assertThatThrownBy(() -> new StudentEnrollmentSpan(null, FROM, null, null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new StudentEnrollmentSpan(STUDENT, null, null, null))
        .isInstanceOf(IllegalArgumentException.class);
    StudentEnrollmentSpan span =
        new StudentEnrollmentSpan(
            STUDENT, FROM.plusNanos(999), TO.plusNanos(999), TO.plusNanos(1999));
    assertThat(span.startedAt()).isEqualTo(FROM);
    assertThat(span.endedAt()).isEqualTo(TO);
    assertThat(span.classroomArchivedAt()).isEqualTo(TO.plusNanos(1000));
  }

  @Test
  void countsDistinctStudentsAndExcludesStudentWithOnlyExemptEnrollment() {
    UUID reenrolled = UUID.randomUUID();
    UUID exempt = UUID.randomUUID();
    assertThat(
            ActiveStudentRule.countedStudents(
                FROM,
                TO,
                List.of(
                    new StudentEnrollmentSpan(STUDENT, FROM, null, null),
                    new StudentEnrollmentSpan(reenrolled, FROM, at(86400L), null),
                    new StudentEnrollmentSpan(reenrolled, at(172800L), null, null),
                    new StudentEnrollmentSpan(exempt, FROM, at(3600L), null))))
        .containsExactlyInAnyOrder(STUDENT, reenrolled);
  }

  private static Instant at(Long seconds) {
    return seconds == null ? null : FROM.plusSeconds(seconds);
  }
}
