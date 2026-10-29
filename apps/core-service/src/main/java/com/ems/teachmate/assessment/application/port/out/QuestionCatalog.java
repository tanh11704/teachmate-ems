package com.ems.teachmate.assessment.application.port.out;

import com.ems.teachmate.assessment.application.query.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.*;

public interface QuestionCatalog {
  List<CatalogQuestion> resolve(
      TenantContext tenant, List<ItemRef> refs, Set<ItemRef> requireCurrent);
}
