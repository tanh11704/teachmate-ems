package com.ems.teachmate.questionbank.application.port.out;

import com.ems.teachmate.questionbank.application.query.QuestionAuditView;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.questionbank.domain.model.QuestionLifecycle;
import java.util.List;
import java.util.UUID;

public interface QuestionAuditStore {
  void appendTransition(Question question, UUID actorId, QuestionLifecycle from);

  void appendHandoverArchive(
      Question question, UUID actorId, QuestionLifecycle from, String reason);

  void appendOwnershipTransfer(
      Question question, UUID actorId, UUID previousAuthorId, String reason);

  void append(Question question, UUID actorId, String action);

  List<QuestionAuditView> history(UUID workspaceId, UUID questionId);
}
