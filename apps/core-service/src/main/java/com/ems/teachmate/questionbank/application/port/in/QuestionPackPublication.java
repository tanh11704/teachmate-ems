package com.ems.teachmate.questionbank.application.port.in;

import com.ems.teachmate.questionbank.domain.model.QuestionPack.Publication;
import java.util.UUID;

/**
 * Internal entry point for TM-154. Call in the transaction that verifies the exact reviewed draft
 * and publishes the marketplace listing. The review workflow supplies the reviewed revision and
 * reviewer who verified distribution rights. The immutable snapshot stamps that verification.
 */
public interface QuestionPackPublication {
  Publication freezeReviewedDraft(
      UUID platformWorkspaceId, UUID packId, int reviewedDraftRevision, UUID reviewerId);
}
