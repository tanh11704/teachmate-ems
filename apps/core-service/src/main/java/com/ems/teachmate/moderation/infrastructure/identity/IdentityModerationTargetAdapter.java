package com.ems.teachmate.moderation.infrastructure.identity;

import com.ems.teachmate.identity.application.command.ChangeAccountLockCommand;
import com.ems.teachmate.identity.application.port.in.AccountModerationPort;
import com.ems.teachmate.identity.application.port.in.PlatformAdministrationUseCase;
import com.ems.teachmate.moderation.application.port.out.*;
import com.ems.teachmate.moderation.application.query.ModerationViews.Target;
import com.ems.teachmate.moderation.domain.exception.ModerationTargetNotFoundException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
class IdentityModerationTargetAdapter
    implements ModerationTargetDirectory, PlatformPermissionChecker, ModerationEnforcement {
  private final AccountModerationPort accounts;
  private final PlatformAdministrationUseCase administration;

  IdentityModerationTargetAdapter(
      AccountModerationPort accounts, PlatformAdministrationUseCase administration) {
    this.accounts = accounts;
    this.administration = administration;
  }

  @Override
  public Map<UUID, Target> targets(Collection<UUID> ids) {
    return accounts.accounts(ids).entrySet().stream()
        .collect(
            Collectors.toMap(
                Map.Entry::getKey,
                entry ->
                    new Target(
                        entry.getKey(),
                        entry.getValue().displayName(),
                        entry.getValue().status())));
  }

  @Override
  public Map<UUID, String> moderatorEmails(UUID actorId, Collection<UUID> ids) {
    return accounts.moderatorEmails(actorId, ids);
  }

  @Override
  public boolean isModerator(UUID actorId) {
    return accounts.hasPlatformPermission(actorId, AccountModerationPort.MODERATION_MANAGE);
  }

  @Override
  public boolean canManageSystem(UUID actorId) {
    return accounts.hasPlatformPermission(actorId, "SYSTEM_MANAGE");
  }

  @Override
  public boolean isActive(UUID actorId) {
    AccountModerationPort.AccountDisplay actor = accounts.accounts(List.of(actorId)).get(actorId);
    return actor != null && "ACTIVE".equals(actor.status());
  }

  @Override
  public boolean canReport(UUID actorId) {
    return accounts.canReport(actorId);
  }

  @Override
  public void hideAvatar(UUID actorId, UUID accountId) {
    if (!accounts.clearAvatar(actorId, accountId)) {
      throw new ModerationTargetNotFoundException();
    }
  }

  @Override
  public UUID lock(UUID actorId, UUID accountId, String reason, String correlationId) {
    return administration
        .changeAccountLock(
            new ChangeAccountLockCommand(actorId, accountId, true, reason, correlationId))
        .id();
  }

  @Override
  public void reverseLock(
      UUID actorId, UUID accountId, UUID lockActionId, String reason, String correlationId) {
    administration.changeAccountLock(
        new ChangeAccountLockCommand(
            actorId, accountId, false, reason, correlationId, lockActionId));
  }
}
