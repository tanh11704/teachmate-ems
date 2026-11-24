package com.ems.teachmate.subscription.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ems.teachmate.classroom.application.port.in.EnrollmentActivityQuery;
import com.ems.teachmate.subscription.application.port.in.ActiveStudentMeterUseCase;
import com.ems.teachmate.subscription.infrastructure.jobs.ActiveStudentCycleCloseJob;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class ActiveStudentCycleCloseJobTests {
  @Test
  void closesPreviousVietnamMonthAndContinuesAfterWorkspaceFailure(CapturedOutput output) {
    ZoneId zone = ZoneId.of("Asia/Ho_Chi_Minh");
    Clock clock = Clock.fixed(Instant.parse("2026-11-30T19:00:00Z"), zone);
    EnrollmentActivityQuery enrollment = mock(EnrollmentActivityQuery.class);
    ActiveStudentMeterUseCase meter = mock(ActiveStudentMeterUseCase.class);
    UUID first = UUID.randomUUID();
    UUID second = UUID.randomUUID();
    YearMonth november = YearMonth.of(2026, 11);
    when(enrollment.workspacesWithEnrollmentBetween(
            Instant.parse("2026-10-31T17:00:00Z"), Instant.parse("2026-11-30T17:00:00Z")))
        .thenReturn(List.of(first, second));
    when(meter.closeCycle(first, november))
        .thenThrow(new IllegalStateException("private exception detail"));
    new ActiveStudentCycleCloseJob(enrollment, meter, clock, zone).closePreviousMonth();
    verify(meter).closeCycle(first, november);
    verify(meter).closeCycle(second, november);
    assertThat(output.getAll())
        .contains("workspace id=" + first + " error=IllegalStateException")
        .contains("month=2026-11 workspaces=2 failures=1")
        .doesNotContain("private exception detail", "java.lang.IllegalStateException");
  }

  @Test
  void disablesJobViaProperty() {
    new ApplicationContextRunner()
        .withUserConfiguration(ActiveStudentCycleCloseJob.class)
        .withPropertyValues("teachmate.subscription.meter.enabled=false")
        .run(context -> assertThat(context).doesNotHaveBean(ActiveStudentCycleCloseJob.class));
  }
}
