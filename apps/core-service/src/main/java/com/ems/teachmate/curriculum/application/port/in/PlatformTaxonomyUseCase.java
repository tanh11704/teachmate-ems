package com.ems.teachmate.curriculum.application.port.in;

import com.ems.teachmate.curriculum.application.query.PlatformTaxonomyTreeView;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;

public interface PlatformTaxonomyUseCase {
  List<PlatformTaxonomyTreeView.Summary> subjects(TenantContext tenant);

  PlatformTaxonomyTreeView tree(TenantContext tenant, UUID subjectId);
}
