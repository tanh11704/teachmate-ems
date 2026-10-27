package com.ems.teachmate.classroom.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.classroom.domain.model.EnrollmentStatus;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity.EnrollmentPeriodEntity;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository.JpaEnrollmentPeriodRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
class JpaEnrollmentPeriods {
  private final JpaEnrollmentPeriodRepository periods;

  void open(UUID workspaceId, UUID enrollmentId, Instant startedAt, UUID actor) {
    EnrollmentPeriodEntity period = new EnrollmentPeriodEntity();
    period.setId(UUID.randomUUID());
    period.setWorkspaceId(workspaceId);
    period.setEnrollmentId(enrollmentId);
    period.setStartedAt(startedAt.truncatedTo(ChronoUnit.MICROS));
    period.setStartedBy(actor);
    periods.saveAndFlush(period);
  }

  void close(
      UUID workspaceId,
      UUID enrollmentId,
      EnrollmentStatus endStatus,
      Instant endedAt,
      UUID actor) {
    Optional<EnrollmentPeriodEntity> open =
        periods.findByWorkspaceIdAndEnrollmentIdAndEndedAtIsNull(workspaceId, enrollmentId);
    if (open.isEmpty()) {
      // Legacy inconsistency must not prevent withdrawal/removal. Do not rewrite closed history.
      log.warn(
          "Enrollment has no open period: workspaceId={} enrollmentId={}",
          workspaceId,
          enrollmentId);
      return;
    }
    EnrollmentPeriodEntity period = open.get();
    period.setEndedAt(endedAt.truncatedTo(ChronoUnit.MICROS));
    period.setEndStatus(endStatus);
    period.setEndedBy(actor);
    periods.saveAndFlush(period);
  }
}
