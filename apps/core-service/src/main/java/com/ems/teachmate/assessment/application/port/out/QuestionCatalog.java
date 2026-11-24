package com.ems.teachmate.assessment.application.port.out;

import com.ems.teachmate.assessment.application.query.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.*;

public interface QuestionCatalog {
  List<List<com.ems.teachmate.assessment.domain.model.BlueprintSelector.CandidateRef>> candidates(
      TenantContext tenant, List<com.ems.teachmate.assessment.domain.model.BlueprintCell> cells);

  List<CatalogQuestion> resolve(
      TenantContext tenant, List<ItemRef> refs, Set<ItemRef> requireCurrent);
}
