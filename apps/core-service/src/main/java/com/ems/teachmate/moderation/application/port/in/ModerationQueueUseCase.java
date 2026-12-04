package com.ems.teachmate.moderation.application.port.in;

import com.ems.teachmate.moderation.application.command.DecideCaseCommand;
import com.ems.teachmate.moderation.application.query.ModerationViews.*;
import com.ems.teachmate.moderation.domain.model.CaseStatus;
import java.util.UUID;

public interface ModerationQueueUseCase {
  Page<CaseItem> listCases(UUID actorId, CaseStatus status, int limit, Cursor cursor);

  CaseDetail caseDetail(UUID actorId, UUID caseId);

  Decision decide(DecideCaseCommand command);
}
