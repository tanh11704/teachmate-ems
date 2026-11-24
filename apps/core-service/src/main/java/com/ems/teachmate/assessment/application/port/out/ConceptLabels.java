package com.ems.teachmate.assessment.application.port.out;

import com.ems.teachmate.assessment.application.query.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.*;

public interface ConceptLabels {
  Map<UUID, ConceptLabel> visible(TenantContext tenant, Collection<UUID> ids);
}
