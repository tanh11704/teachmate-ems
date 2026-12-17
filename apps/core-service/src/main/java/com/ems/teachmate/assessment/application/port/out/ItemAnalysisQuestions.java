package com.ems.teachmate.assessment.application.port.out;

import com.ems.teachmate.assessment.domain.model.ItemAnalysisQuestion;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;

public interface ItemAnalysisQuestions {
  List<ItemAnalysisQuestion> pinned(
      TenantContext tenant, UUID publicationId, List<UUID> questionIds);
}
