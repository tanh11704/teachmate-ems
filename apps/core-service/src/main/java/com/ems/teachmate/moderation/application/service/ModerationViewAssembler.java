package com.ems.teachmate.moderation.application.service;

import com.ems.teachmate.moderation.application.port.out.ModerationStore.AppealContext;
import com.ems.teachmate.moderation.application.query.ModerationViews.*;
import com.ems.teachmate.moderation.domain.model.Appeal;
import com.ems.teachmate.moderation.domain.model.ModerationDecision;
import java.util.Map;
import java.util.UUID;

final class ModerationViewAssembler {
  private ModerationViewAssembler() {}

  static Target target(UUID id, Map<UUID, Target> targets) {
    return targets.getOrDefault(id, new Target(id, null, null));
  }

  static Decision decision(ModerationDecision decision, Map<UUID, String> emails) {
    return new Decision(
        decision.id(),
        decision.action(),
        decision.reason(),
        new Moderator(decision.moderatorId(), emails.get(decision.moderatorId())),
        decision.decidedAt(),
        decision.appealId());
  }

  static AdminAppeal adminAppeal(
      AppealContext context, Map<UUID, Target> targets, Map<UUID, String> emails) {
    Appeal appeal = context.appeal();
    UUID resolver = appeal.resolverId();
    return new AdminAppeal(
        appeal.id(),
        context.original().caseId(),
        appeal.decisionId(),
        context.original().action(),
        target(context.targetId(), targets),
        appeal.statement(),
        appeal.status(),
        resolver == null ? null : new Moderator(resolver, emails.get(resolver)),
        appeal.resolutionReason(),
        appeal.createdAt(),
        appeal.resolvedAt());
  }

  static MyAppeal myAppeal(Appeal appeal) {
    return appeal == null
        ? null
        : new MyAppeal(appeal.id(), appeal.status(), appeal.createdAt(), appeal.resolvedAt());
  }
}
