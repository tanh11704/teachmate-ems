package com.ems.teachmate.attempt.application.port.in;

import com.ems.teachmate.attempt.application.query.FinalizedItemResult;
import java.util.List;
import java.util.UUID;

/**
 * Internal cross-module read boundary for item analysis. The caller must verify active workspace
 * membership and permission to view the publication's results before calling. Results contain no
 * free-text answers or answer keys.
 */
public interface FinalizedItemResults {
  List<FinalizedItemResult> findLatestForPublication(
      UUID workspaceId, UUID assessmentId, UUID publicationId);
}
