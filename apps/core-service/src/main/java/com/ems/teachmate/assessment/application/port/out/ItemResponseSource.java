package com.ems.teachmate.assessment.application.port.out;

import com.ems.teachmate.assessment.domain.model.FinalizedItemResponse;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ItemResponseSource {
  /**
   * Read a consistent view of the latest finalized scoring revisions, including ineligible
   * revisions that supersede previously eligible ones. Filter by all three IDs. Empty Optional
   * means no source is connected; a present empty list means there are no finalized responses.
   */
  Optional<List<FinalizedItemResponse>> findFinalized(
      UUID workspaceId, UUID assessmentId, UUID publicationId);
}
