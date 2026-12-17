package com.ems.teachmate.questionbank.application.port.out;

import com.ems.teachmate.questionbank.application.port.in.QuestionPackAuthoring.Candidate;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackAuthoring.DraftSummary;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackAuthoring.Page;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackReview.ReviewSummary;
import com.ems.teachmate.questionbank.domain.model.QuestionPack;
import com.ems.teachmate.questionbank.domain.model.QuestionPack.Item;
import com.ems.teachmate.questionbank.domain.model.QuestionPack.Publication;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface QuestionPackStore {
  Page<DraftSummary> list(UUID workspaceId, int page, int size);

  Page<ReviewSummary> reviewQueue(UUID workspaceId, int page, int size);

  Page<Candidate> candidates(UUID workspaceId, String query, int page, int size);

  Optional<QuestionPack> find(UUID workspaceId, UUID packId, boolean lock);

  void save(UUID workspaceId, QuestionPack pack);

  void saveReviewState(UUID workspaceId, QuestionPack pack);

  void auditDraft(UUID workspaceId, QuestionPack pack, boolean created);

  void audit(UUID workspaceId, UUID packId, UUID actorId, Instant at, Action action, Item item);

  void auditReview(
      UUID workspaceId,
      UUID packId,
      UUID actorId,
      Instant at,
      ReviewAction action,
      int draftRevision,
      String note);

  Optional<Publication> publication(UUID workspaceId, UUID packId);

  Optional<QuestionPack> publishedSnapshot(UUID workspaceId, UUID packId, int packVersion);

  void appendPublication(UUID workspaceId, UUID packId, Publication publication);

  enum Action {
    ITEM_ADDED,
    ITEM_REMOVED,
    DECLARATION_UPDATED
  }

  enum ReviewAction {
    REVIEW_SUBMITTED,
    REVIEW_RETURNED
  }
}
