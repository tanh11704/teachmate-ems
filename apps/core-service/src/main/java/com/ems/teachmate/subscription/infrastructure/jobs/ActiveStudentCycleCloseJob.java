package com.ems.teachmate.subscription.infrastructure.jobs;

import com.ems.teachmate.classroom.application.port.in.EnrollmentActivityQuery;
import com.ems.teachmate.observability.JobCorrelation;
import com.ems.teachmate.subscription.application.port.in.ActiveStudentMeterUseCase;
import com.ems.teachmate.subscription.domain.model.BillingCycle;
import java.time.Clock;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
    prefix = "teachmate.subscription.meter",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = true)
public class ActiveStudentCycleCloseJob {
  private static final Logger LOG = LoggerFactory.getLogger(ActiveStudentCycleCloseJob.class);
  private final EnrollmentActivityQuery enrollment;
  private final ActiveStudentMeterUseCase meter;
  private final Clock clock;
  private final ZoneId zone;

  public ActiveStudentCycleCloseJob(
      EnrollmentActivityQuery enrollment,
      ActiveStudentMeterUseCase meter,
      Clock clock,
      @Value("${teachmate.time-zone:Asia/Ho_Chi_Minh}") ZoneId zone) {
    this.enrollment = enrollment;
    this.meter = meter;
    this.clock = clock;
    this.zone = zone;
  }

  @Scheduled(
      cron = "${teachmate.subscription.meter.cron:0 0 2 1 * *}",
      zone = "${teachmate.time-zone:Asia/Ho_Chi_Minh}")
  public void closePreviousMonth() {
    JobCorrelation.run("active-student-cycle-close", this::runCycle);
  }

  private void runCycle() {
    BillingCycle cycle = BillingCycle.of(clock.instant(), zone).previous();
    List<UUID> workspaces =
        enrollment.workspacesWithEnrollmentBetween(cycle.startsAt(zone), cycle.endsAt(zone));
    int failures = 0;
    for (UUID workspaceId : workspaces) {
      try {
        meter.closeCycle(workspaceId, cycle.month());
      } catch (RuntimeException failure) {
        failures++;
        LOG.warn(
            "Không thể chốt số học sinh hoạt động cho workspace id={} error={}",
            workspaceId,
            failure.getClass().getSimpleName());
      }
    }
    LOG.info(
        "Đã chạy chốt số học sinh hoạt động month={} workspaces={} failures={}",
        cycle.month(),
        workspaces.size(),
        failures);
  }
}
