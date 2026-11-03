package com.ems.teachmate.curriculum.application.port.in;

import com.ems.teachmate.curriculum.domain.model.TaxonomyChange;
import com.ems.teachmate.curriculum.domain.model.TaxonomyRelease;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;

public interface TaxonomyPublishingUseCase {
  DraftChanges changes(TenantContext tenant);

  TaxonomyRelease publish(TenantContext tenant, String note, Integer expectedVersion);

  ReleasesPage history(TenantContext tenant, int page, int size);

  record ReleasesPage(
      List<TaxonomyRelease> items,
      int page,
      int size,
      long totalItems,
      int totalPages,
      boolean hasNext) {
    public ReleasesPage {
      items = List.copyOf(items);
    }
  }

  record DraftChanges(int baseVersion, List<TaxonomyChange> items) {
    public DraftChanges {
      items = List.copyOf(items);
    }
  }
}
