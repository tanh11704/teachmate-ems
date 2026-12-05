package com.ems.teachmate.moderation.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import com.ems.teachmate.audit.application.command.RecordAuditCommand;
import com.ems.teachmate.audit.application.port.in.AuditTrailRecorder;
import com.ems.teachmate.audit.domain.model.AuditSource;
import com.ems.teachmate.moderation.application.command.*;
import com.ems.teachmate.moderation.application.port.out.*;
import com.ems.teachmate.moderation.application.port.out.ModerationStore.AppealContext;
import com.ems.teachmate.moderation.application.query.ModerationViews.Target;
import com.ems.teachmate.moderation.application.service.AbuseReportService;
import com.ems.teachmate.moderation.application.service.AppealService;
import com.ems.teachmate.moderation.application.service.ModerationQueueService;
import com.ems.teachmate.moderation.domain.exception.ModerationAccessDeniedException;
import com.ems.teachmate.moderation.domain.model.*;
import com.ems.teachmate.notification.application.port.in.ModerationNotices;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ModerationQueueServiceTests {
  private final ModerationStore store = mock(ModerationStore.class);
  private final PlatformPermissionChecker permissions = mock(PlatformPermissionChecker.class);
  private final ModerationTargetDirectory directory = mock(ModerationTargetDirectory.class);
  private final ModerationEnforcement enforcement = mock(ModerationEnforcement.class);
  private final ModerationNotices notices = mock(ModerationNotices.class);
  private final AuditTrailRecorder audit = mock(AuditTrailRecorder.class);
  private final ReportRateLimit rateLimit = mock(ReportRateLimit.class);
  private final Clock clock = Clock.fixed(Instant.parse("2026-12-05T00:00:00Z"), ZoneOffset.UTC);
  private final UUID moderator = UUID.randomUUID(),
      target = UUID.randomUUID(),
      caseId = UUID.randomUUID();
  private final ModerationCase open =
      new ModerationCase(
          caseId,
          ModerationTargetType.ACCOUNT,
          target,
          CaseStatus.OPEN,
          100,
          clock.instant(),
          null,
          100);
  private final ModerationQueueService queue =
      new ModerationQueueService(store, permissions, directory, enforcement, audit, notices, clock);

  @BeforeEach
  void allowModerator() {
    when(permissions.isModerator(moderator)).thenReturn(true);
  }

  @Test
  void cannotLockWithoutSystemManage() {
    assertThatThrownBy(() -> queue.decide(lockCommand()))
        .isInstanceOf(ModerationAccessDeniedException.class);
    verifyNoInteractions(enforcement, store, audit);
  }

  @Test
  void lockDelegatesWithReasonAndAppendsAudit() {
    when(permissions.canManageSystem(moderator)).thenReturn(true);
    when(store.lockCase(caseId)).thenReturn(Optional.of(open));
    UUID lockId = UUID.randomUUID();
    when(enforcement.lock(moderator, target, "Lý do mẫu", "test")).thenReturn(lockId);
    assertThat(queue.decide(lockCommand()).action()).isEqualTo(ModerationAction.LOCK);
    verify(enforcement).lock(moderator, target, "Lý do mẫu", "test");
    ArgumentCaptor<ModerationDecision> decision = ArgumentCaptor.forClass(ModerationDecision.class);
    verify(store).appendDecision(decision.capture());
    assertThat(decision.getValue().lockActionId()).isEqualTo(lockId);
    ArgumentCaptor<RecordAuditCommand> entry = ArgumentCaptor.forClass(RecordAuditCommand.class);
    verify(audit).record(entry.capture());
    assertThat(entry.getValue().source()).isEqualTo(AuditSource.MODERATION);
    assertThat(entry.getValue().action()).isEqualTo("CASE_LOCK");
    assertThat(entry.getValue().next()).containsEntry("status", "RESOLVED");
  }

  @Test
  void manyReportsNeverEnforceAction() {
    UUID reporter = UUID.randomUUID();
    when(permissions.canReport(reporter)).thenReturn(true);
    when(directory.targets(List.of(target)))
        .thenReturn(Map.of(target, new Target(target, "Mẫu", "ACTIVE")));
    when(store.lockOrCreateOpenCase(ModerationTargetType.ACCOUNT, target, clock.instant()))
        .thenReturn(open);
    when(store.addReport(any())).thenReturn(true);
    AbuseReportService reports =
        new AbuseReportService(store, directory, permissions, rateLimit, clock);
    assertThat(
            reports
                .submit(
                    new SubmitReportCommand(
                        reporter, ModerationTargetType.ACCOUNT, target, ReportCategory.SPAM, null))
                .status())
        .isEqualTo("RECEIVED");
    verify(store).incrementReportCount(caseId);
    verifyNoInteractions(enforcement, audit);
    verify(store, never()).appendDecision(any());
  }

  @Test
  void overturningALockAppendsReversalAndTargetsOriginalLock() {
    when(permissions.canManageSystem(moderator)).thenReturn(true);
    ModerationCase closed = open.resolve(ModerationAction.LOCK, 100, clock.instant());
    when(store.lockCase(caseId)).thenReturn(Optional.of(closed));
    UUID lockId = UUID.randomUUID();
    ModerationDecision original =
        new ModerationDecision(
            UUID.randomUUID(),
            caseId,
            UUID.randomUUID(),
            ModerationAction.LOCK,
            "Lý do khóa",
            null,
            lockId,
            "original",
            clock.instant());
    Appeal appeal = Appeal.submit(original, target, target, "Đề nghị xem lại", clock);
    when(store.findAppeal(appeal.id()))
        .thenReturn(Optional.of(new AppealContext(appeal, original, target)));
    AppealService service =
        new AppealService(store, permissions, directory, enforcement, audit, notices, clock);
    assertThat(
            service
                .resolveAppeal(
                    new ResolveAppealCommand(
                        moderator, appeal.id(), AppealOutcome.OVERTURN, "Đã kiểm tra", "test"))
                .status())
        .isEqualTo(AppealStatus.OVERTURNED);
    verify(enforcement).reverseLock(moderator, target, lockId, "Đã kiểm tra", "test");
    verify(store)
        .appendDecision(
            argThat(
                decision ->
                    decision.action() == ModerationAction.REVERSE
                        && appeal.id().equals(decision.appealId())));
    verify(audit)
        .record(
            argThat(
                entry ->
                    entry.source() == AuditSource.MODERATION
                        && "APPEAL_OVERTURNED".equals(entry.action())));
  }

  private DecideCaseCommand lockCommand() {
    return new DecideCaseCommand(
        moderator, caseId, ModerationAction.LOCK, "  Lý do mẫu  ", 100, "test");
  }
}
