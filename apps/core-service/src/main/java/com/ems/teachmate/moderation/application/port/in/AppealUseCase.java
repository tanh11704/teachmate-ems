package com.ems.teachmate.moderation.application.port.in;

import com.ems.teachmate.moderation.application.command.ResolveAppealCommand;
import com.ems.teachmate.moderation.application.command.SubmitAppealCommand;
import com.ems.teachmate.moderation.application.query.ModerationViews.*;
import com.ems.teachmate.moderation.domain.model.AppealStatus;
import java.util.List;
import java.util.UUID;

public interface AppealUseCase {
  List<MyDecision> myDecisions(UUID actorId);

  MyAppeal submitAppeal(SubmitAppealCommand command);

  Page<AdminAppeal> listAppeals(UUID actorId, AppealStatus status, int limit, Cursor cursor);

  AdminAppeal resolveAppeal(ResolveAppealCommand command);
}
