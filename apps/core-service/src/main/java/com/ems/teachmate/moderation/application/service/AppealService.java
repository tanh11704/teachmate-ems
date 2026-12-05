package com.ems.teachmate.moderation.application.service;

import static com.ems.teachmate.moderation.application.service.ModerationRequests.*;
import static com.ems.teachmate.moderation.application.service.ModerationViewAssembler.*;

import com.ems.teachmate.audit.application.command.RecordAuditCommand;
import com.ems.teachmate.audit.application.port.in.AuditTrailRecorder;
import com.ems.teachmate.audit.domain.model.AuditSource;
import com.ems.teachmate.moderation.application.command.ResolveAppealCommand;
import com.ems.teachmate.moderation.application.command.SubmitAppealCommand;
import com.ems.teachmate.moderation.application.port.in.AppealUseCase;
import com.ems.teachmate.moderation.application.port.out.*;
import com.ems.teachmate.moderation.application.port.out.ModerationStore.AppealContext;
import com.ems.teachmate.moderation.application.port.out.ModerationStore.DecisionContext;
import com.ems.teachmate.moderation.application.query.ModerationViews.*;
import com.ems.teachmate.moderation.domain.exception.*;
import com.ems.teachmate.moderation.domain.model.*;
import com.ems.teachmate.notification.application.port.in.ModerationNotices;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AppealService implements AppealUseCase {
  private final ModerationStore store;
  private final PlatformPermissionChecker permissions;
  private final ModerationTargetDirectory directory;
  private final ModerationEnforcement enforcement;
  private final AuditTrailRecorder audit;
  private final ModerationNotices notices;
  private final Clock clock;

  public AppealService(
      ModerationStore store,
      PlatformPermissionChecker permissions,
      ModerationTargetDirectory directory,
      ModerationEnforcement enforcement,
      AuditTrailRecorder audit,
      ModerationNotices notices,
      Clock clock) {
    this.store = store;
    this.permissions = permissions;
    this.directory = directory;
    this.enforcement = enforcement;
    this.audit = audit;
    this.notices = notices;
    this.clock = clock;
  }

  @Override
  @Transactional(readOnly = true)
  public List<MyDecision> myDecisions(UUID actorId) {
    requireActive(actorId);
    return store.decisionsAgainst(actorId).stream()
        .map(
            row ->
                new MyDecision(
                    row.decision().id(),
                    row.decision().action(),
                    row.decision().publicReason(),
                    row.decision().decidedAt(),
                    row.decision().appealDeadline(),
                    myAppeal(row.appeal())))
        .toList();
  }

  @Override
  @Transactional
  public MyAppeal submitAppeal(SubmitAppealCommand command) {
    requireActive(command.actorId());
    String statement = text(command.statement(), "/statement", 1000, true);
    DecisionContext context =
        store.findDecision(command.decisionId()).orElseThrow(AppealNotAllowedException::new);
    if (context.alreadyAppealed() && context.targetId().equals(command.actorId())) {
      throw new AppealExistsException();
    }
    Appeal appeal =
        Appeal.submit(context.decision(), context.targetId(), command.actorId(), statement, clock);
    if (!store.addAppeal(appeal)) {
      throw new AppealExistsException();
    }
    return myAppeal(appeal);
  }

  @Override
  @Transactional(readOnly = true)
  public Page<AdminAppeal> listAppeals(
      UUID actorId, AppealStatus status, int limit, Cursor cursor) {
    requireModerator(actorId);
    pageSize(limit);
    List<AppealContext> rows = store.listAppeals(status, limit + 1, cursor);
    Map<UUID, Target> targets =
        directory.targets(rows.stream().map(AppealContext::targetId).distinct().toList());
    Map<UUID, String> emails =
        directory.moderatorEmails(
            actorId,
            rows.stream()
                .map(row -> row.appeal().resolverId())
                .filter(Objects::nonNull)
                .distinct()
                .toList());
    List<AdminAppeal> items = rows.stream().map(row -> adminAppeal(row, targets, emails)).toList();
    return Page.from(items, limit, item -> new Cursor(item.createdAt(), item.id()));
  }

  @Override
  @Transactional
  public AdminAppeal resolveAppeal(ResolveAppealCommand command) {
    requireModerator(command.actorId());
    AppealOutcome outcome = required(command.outcome(), "/outcome");
    String reason = text(command.reason(), "/reason", 500, true);
    UUID caseId = findAppeal(command.appealId()).original().caseId();
    store.lockCase(caseId).orElseThrow(ModerationCaseNotFoundException::new);
    requireModerator(command.actorId());
    AppealContext context = findAppeal(command.appealId());
    ModerationDecision original = context.original();

    Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
    Appeal resolved = context.appeal().resolve(original, command.actorId(), outcome, reason, now);
    if (outcome == AppealOutcome.OVERTURN) {
      if (original.action() == ModerationAction.LOCK) {
        if (!permissions.canManageSystem(command.actorId())) {
          throw new ModerationAccessDeniedException();
        }
        enforcement.reverseLock(
            command.actorId(),
            context.targetId(),
            original.lockActionId(),
            reason,
            command.correlationId());
      }
      store.appendDecision(
          new ModerationDecision(
              UUID.randomUUID(),
              caseId,
              command.actorId(),
              ModerationAction.REVERSE,
              reason,
              resolved.id(),
              null,
              command.correlationId(),
              now));
    }
    store.saveAppealResolution(resolved);
    audit.record(
        new RecordAuditCommand(
            AuditSource.MODERATION,
            "APPEAL_" + resolved.status().name(),
            command.actorId(),
            null,
            "MODERATION_CASE",
            caseId.toString(),
            reason,
            Map.of("status", AppealStatus.OPEN.name()),
            Map.of(
                "status",
                resolved.status().name(),
                "action",
                outcome == AppealOutcome.OVERTURN
                    ? ModerationAction.REVERSE.name()
                    : original.action().name()),
            now));
    notices.notify(
        context.targetId(),
        resolved.id(),
        "Khiếu nại của bạn đã được giải quyết",
        outcome == AppealOutcome.UPHOLD
            ? "Quyết định kiểm duyệt được giữ nguyên sau khi xem xét khiếu nại."
            : "Quyết định kiểm duyệt đã được đảo ngược sau khi xem xét khiếu nại.");
    return adminAppeal(
        new AppealContext(resolved, original, context.targetId()),
        directory.targets(List.of(context.targetId())),
        directory.moderatorEmails(command.actorId(), List.of(command.actorId())));
  }

  private AppealContext findAppeal(UUID id) {
    return store.findAppeal(id).orElseThrow(ModerationCaseNotFoundException::new);
  }

  private void requireModerator(UUID actorId) {
    if (!permissions.isModerator(actorId)) {
      throw new ModerationAccessDeniedException();
    }
  }

  private void requireActive(UUID actorId) {
    if (!permissions.isActive(actorId)) {
      throw new ModerationAccessDeniedException();
    }
  }
}
