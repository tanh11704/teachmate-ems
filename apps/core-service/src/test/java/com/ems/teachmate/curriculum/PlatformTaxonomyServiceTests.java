package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.ems.teachmate.curriculum.application.port.out.TaxonomyReleaseStore;
import com.ems.teachmate.curriculum.application.service.PlatformTaxonomyService;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumNotFoundException;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PlatformTaxonomyServiceTests {
  @Test
  void checksPermissionBeforeLookupAndHandlesUnpublishedTaxonomy() {
    TaxonomyReleaseStore store = mock(TaxonomyReleaseStore.class);
    RbacStore rbac = mock(RbacStore.class);
    TenantContext tenant = new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "test");
    PlatformTaxonomyService service = new PlatformTaxonomyService(store, rbac);
    assertThatThrownBy(() -> service.subjects(tenant))
        .isInstanceOf(CurriculumAccessDeniedException.class);
    assertThatThrownBy(() -> service.tree(tenant, UUID.randomUUID()))
        .isInstanceOf(CurriculumAccessDeniedException.class);
    verifyNoInteractions(store);
    when(rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CONTENT_READ"))
        .thenReturn(true);
    assertThat(service.subjects(tenant)).isEmpty();
    assertThatThrownBy(() -> service.tree(tenant, UUID.randomUUID()))
        .isInstanceOf(CurriculumNotFoundException.class);
  }
}
