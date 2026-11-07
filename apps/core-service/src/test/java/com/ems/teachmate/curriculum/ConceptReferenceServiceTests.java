package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.ems.teachmate.curriculum.application.port.out.ConceptReferenceStore;
import com.ems.teachmate.curriculum.application.query.ConceptReference;
import com.ems.teachmate.curriculum.application.query.ConceptReferenceSource;
import com.ems.teachmate.curriculum.application.service.ConceptReferenceService;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class ConceptReferenceServiceTests {
  private final ConceptReferenceStore store = mock(ConceptReferenceStore.class);
  private final RbacStore rbac = mock(RbacStore.class);
  private final TenantContext tenant =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "test");
  private final ConceptReferenceService service = new ConceptReferenceService(store, rbac);

  @Test
  void rejectsReadersWithoutPermissionBeforeAnyLookup() {
    List<UUID> ids = List.of(UUID.randomUUID());

    assertThatThrownBy(() -> service.selectable(tenant, ids))
        .isInstanceOf(CurriculumAccessDeniedException.class);
    assertThatThrownBy(() -> service.labels(tenant, ids))
        .isInstanceOf(CurriculumAccessDeniedException.class);
    verifyNoInteractions(store);
  }

  @Test
  void mergesBothSourcesInRequestOrderAndLooksUpDuplicatesOnce() {
    allowRead();
    UUID own = UUID.randomUUID();
    UUID platform = UUID.randomUUID();
    UUID unknown = UUID.randomUUID();
    List<UUID> distinct = List.of(platform, unknown, own);
    ConceptReference ownReference = reference(own, ConceptReferenceSource.WORKSPACE);
    ConceptReference platformReference = reference(platform, ConceptReferenceSource.PLATFORM);
    when(store.lockSelectableInWorkspace(tenant, distinct)).thenReturn(List.of(ownReference));
    when(store.selectablePlatform(distinct)).thenReturn(List.of(platformReference));
    when(store.workspaceLabels(tenant, distinct)).thenReturn(List.of(ownReference));
    when(store.platformLabels(distinct)).thenReturn(List.of(platformReference));
    List<UUID> requested = List.of(platform, unknown, own, platform);

    assertThat(service.selectable(tenant, requested))
        .containsExactly(platformReference, ownReference);
    assertThat(service.labels(tenant, requested)).containsExactly(platformReference, ownReference);
    verify(store).lockSelectableInWorkspace(tenant, distinct);
    verify(store).workspaceLabels(tenant, distinct);
  }

  @Test
  void acceptsAtMostOneHundredDistinctIds() {
    allowRead();
    List<UUID> hundred = IntStream.range(0, 100).mapToObj(index -> UUID.randomUUID()).toList();
    List<UUID> tooMany = IntStream.range(0, 101).mapToObj(index -> UUID.randomUUID()).toList();
    when(store.lockSelectableInWorkspace(tenant, hundred)).thenReturn(List.of());
    when(store.selectablePlatform(hundred)).thenReturn(List.of());

    assertThat(service.selectable(tenant, hundred)).isEmpty();
    assertThatThrownBy(() -> service.labels(tenant, tooMany))
        .isInstanceOfSatisfying(
            InvalidCurriculumDataException.class,
            exception -> {
              assertThat(exception.errorCode())
                  .isEqualTo(CurriculumErrorCode.CONCEPT_REFERENCE_LIMIT);
              assertThat(exception.field()).isEqualTo("/conceptIds");
            });
  }

  @Test
  void emptyRequestsSkipTheStore() {
    allowRead();

    assertThat(service.selectable(tenant, List.of())).isEmpty();
    assertThat(service.labels(tenant, List.of())).isEmpty();
    verifyNoInteractions(store);
  }

  private void allowRead() {
    when(rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CONTENT_READ"))
        .thenReturn(true);
  }

  private static ConceptReference reference(UUID id, ConceptReferenceSource source) {
    return new ConceptReference(id, "Concept", "Subject", "Chapter", "Lesson", source, true);
  }
}
