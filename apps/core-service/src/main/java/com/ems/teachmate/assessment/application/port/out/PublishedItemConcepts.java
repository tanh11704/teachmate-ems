package com.ems.teachmate.assessment.application.port.out;

import com.ems.teachmate.assessment.application.query.ItemRef;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public interface PublishedItemConcepts {
  Map<UUID, Set<UUID>> conceptIdsByQuestion(
      TenantContext tenant, UUID publicationId, List<ItemRef> items);
}
