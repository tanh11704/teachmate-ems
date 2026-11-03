package com.ems.teachmate.curriculum.application.port.in;

import com.ems.teachmate.curriculum.domain.model.TaxonomyChange;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;

public interface TaxonomyPublishingUseCase {
  DraftChanges changes(TenantContext tenant);

  record DraftChanges(int baseVersion, List<TaxonomyChange> items) {
    public DraftChanges {
      items = List.copyOf(items);
    }
  }
}
