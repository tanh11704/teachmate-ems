package com.ems.teachmate.moderation.application.service;

import static com.ems.teachmate.moderation.application.service.ModerationRequests.*;
import static com.ems.teachmate.moderation.application.service.ModerationViewAssembler.*;

import com.ems.teachmate.audit.application.command.RecordAuditCommand;
import com.ems.teachmate.audit.application.port.in.AuditTrailRecorder;
import com.ems.teachmate.audit.domain.model.AuditSource;
import com.ems.teachmate.moderation.application.command.DecideCaseCommand;
import com.ems.teachmate.moderation.application.port.in.ModerationQueueUseCase;
import com.ems.teachmate.moderation.application.port.out.*;
import com.ems.teachmate.moderation.application.port.out.ModerationStore.AppealContext;
import com.ems.teachmate.moderation.application.port.out.ModerationStore.QueueRow;
import com.ems.teachmate.moderation.application.query.ModerationViews.*;
import com.ems.teachmate.moderation.domain.exception.*;
import com.ems.teachmate.moderation.domain.model.*;
import com.ems.teachmate.notification.application.port.in.ModerationNotices;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ModerationQueueService implements ModerationQueueUseCase {
  private final ModerationStore store;
  private final PlatformPermissionChecker permissions;
  private final ModerationTargetDirectory directory;
  private final ModerationEnforcement enforcement;
  private final AuditTrailRecorder audit;
  private final ModerationNotices notices;
  private final Clock clock;

  public ModerationQueueService(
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
  public Page<CaseItem> listCases(UUID actorId, CaseStatus status, int limit, Cursor cursor) {
    requireModerator(actorId);
    pageSize(limit);
    List<QueueRow> rows = store.listCases(status, limit + 1, cursor);
    Map<UUID, Target> targets =
        directory.targets(
            rows.stream().map(row -> row.moderationCase().targetId()).distinct().toList());
    List<CaseItem> items =
        rows.stream()
            .map(
                row -> {
                  ModerationCase item = row.moderationCase();
                  return new CaseItem(
                      item.id(),
                      item.targetType(),
                      target(item.targetId(), targets),
                      item.status(),
                      item.reportCount(),
                      row.topCategory(),
                      item.openedAt(),
                      item.resolvedAt(),
                      item.version());
                })
            .toList();
    return Page.from(items, limit, item -> new Cursor(item.openedAt(), item.id()));
  }

  @Override
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public CaseDetail caseDetail(UUID actorId, UUID caseId) {
    requireModerator(actorId);
    ModerationCase item = store.findCase(caseId).orElseThrow(ModerationCaseNotFoundException::new);
    Map<UUID, Target> targets = directory.targets(List.of(item.targetId()));
    List<ModerationDecision> decisions = store.decisions(caseId);
    List<AppealContext> appeals = store.appealsForCase(caseId);
    List<UUID> moderators = new ArrayList<>();
    decisions.stream().map(ModerationDecision::moderatorId).forEach(moderators::add);
    appeals.stream()
        .map(row -> row.appeal().resolverId())
        .filter(Objects::nonNull)
        .forEach(moderators::add);
    Map<UUID, String> emails = directory.moderatorEmails(actorId, moderators);
    return new CaseDetail(
        item.id(),
        item.targetType(),
        target(item.targetId(), targets),
        item.status(),
        item.reportCount(),
        item.openedAt(),
        item.resolvedAt(),
        item.version(),
        store.evidence(caseId),
        decisions.stream().map(value -> decision(value, emails)).toList(),
        appeals.stream().map(row -> adminAppeal(row, targets, emails)).toList());
  }

  @Override
  @Transactional
  public Decision decide(DecideCaseCommand command) {
    requireModerator(command.actorId());
    ModerationAction action = required(command.action(), "/action");
    if (action == ModerationAction.REVERSE) {
      throw new InvalidModerationRequestException(
          "/action", "Chỉ đảo ngược quyết định khi xử lý khiếu nại.");
    }
    String reason = text(command.reason(), "/reason", 500, true);
    int version = required(command.expectedVersion(), "/expectedVersion");
    if (version < 0) {
      throw new InvalidModerationRequestException(
          "/expectedVersion", "Phiên bản hồ sơ phải từ 0 trở lên.");
    }
    if (action == ModerationAction.LOCK && !permissions.canManageSystem(command.actorId())) {
      throw new ModerationAccessDeniedException();
    }
    ModerationCase current =
        store.lockCase(command.caseId()).orElseThrow(ModerationCaseNotFoundException::new);
    requireModerator(command.actorId());
    Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
    ModerationCase next = current.resolve(action, version, now);

    if (action == ModerationAction.HIDE_AVATAR) {
      enforcement.hideAvatar(command.actorId(), current.targetId());
    }
    UUID lockActionId =
        action == ModerationAction.LOCK
            ? enforcement.lock(
                command.actorId(), current.targetId(), reason, command.correlationId())
            : null;

    ModerationDecision decision =
        new ModerationDecision(
            UUID.randomUUID(),
            current.id(),
            command.actorId(),
            action,
            reason,
            null,
            lockActionId,
            command.correlationId(),
            now);
    store.closeCase(next);
    store.appendDecision(decision);
    audit.record(
        new RecordAuditCommand(
            AuditSource.MODERATION,
            "CASE_" + action.name(),
            command.actorId(),
            null,
            "MODERATION_CASE",
            current.id().toString(),
            reason,
            Map.of("status", current.status().name()),
            Map.of("status", next.status().name(), "action", action.name()),
            now));
    if (action != ModerationAction.DISMISS) {
      notices.notify(
          current.targetId(),
          decision.id(),
          "Quyết định kiểm duyệt tài khoản",
          decision.publicReason());
    }
    if (action == ModerationAction.LOCK) {
      notices.enqueueLockEmail(
          current.targetId(), decision.id(), decision.appealDeadline(), command.correlationId());
    }
    for (UUID reporter : store.reporters(current.id())) {
      notices.notify(
          reporter,
          current.id(),
          "Báo cáo của bạn đã được xử lý",
          "Cảm ơn bạn đã giúp giữ TeachMate an toàn.");
    }
    return decision(
        decision, directory.moderatorEmails(command.actorId(), List.of(command.actorId())));
  }

  private void requireModerator(UUID actorId) {
    if (!permissions.isModerator(actorId)) {
      throw new ModerationAccessDeniedException();
    }
  }
}
