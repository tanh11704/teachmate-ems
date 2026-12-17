package com.ems.teachmate.questionbank.application.port.in;

import com.ems.teachmate.questionbank.application.port.in.QuestionPackAuthoring.Page;
import com.ems.teachmate.questionbank.domain.model.QuestionPack;
import java.time.Instant;
import java.util.UUID;

/** Internal port for the authorized marketplace review workflow. */
public interface QuestionPackReview {
  Page<ReviewSummary> reviewQueue(UUID platformWorkspaceId, int page, int size);

  QuestionPack reviewDraft(UUID platformWorkspaceId, UUID packId);

  /**
   * Serialize publication with draft changes and concurrent publishers in the caller transaction.
   */
  QuestionPack lockPack(UUID platformWorkspaceId, UUID packId);

  QuestionPack returnToDraft(
      UUID platformWorkspaceId, UUID packId, int expectedRevision, UUID reviewer, String note);

  record ReviewSummary(
      UUID id,
      String title,
      String subject,
      int questionCount,
      int draftRevision,
      UUID submittedBy,
      Instant submittedAt) {}
}
