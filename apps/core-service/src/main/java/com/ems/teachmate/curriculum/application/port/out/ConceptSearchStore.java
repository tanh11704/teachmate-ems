package com.ems.teachmate.curriculum.application.port.out;

import com.ems.teachmate.curriculum.application.query.ConceptSearchResult;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;

public interface ConceptSearchStore {
  /**
   * Reads at most {@code limit} concepts in the tenant and subject without locking rows. Matches
   * literal substrings of concept names ignoring case. Uses chapter, lesson, then concept display
   * order.
   */
  List<ConceptSearchResult> search(TenantContext tenant, UUID subjectId, String query, int limit);
}
