package com.ems.teachmate.assessment.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.assessment.application.port.out.*;
import com.ems.teachmate.assessment.application.query.*;
import com.ems.teachmate.assessment.domain.exception.*;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class AssessmentCompositionServiceTests {
  private final TenantContext tenant =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "test");
  private final UUID id = UUID.randomUUID();
  private final AssessmentItemStore store = mock(AssessmentItemStore.class);
  private final QuestionCatalog catalog = mock(QuestionCatalog.class);
  private final WorkspacePermissions permissions = mock(WorkspacePermissions.class);
  private final Clock clock = Clock.fixed(Instant.parse("2026-10-29T01:00:00Z"), ZoneOffset.UTC);
  private final AssessmentCompositionService service =
      new AssessmentCompositionService(
          store, catalog, new AssessmentAuthorization(permissions), clock);
  private final AssessmentItem item = new AssessmentItem(UUID.randomUUID(), 1, BigDecimal.ONE);
  private final ItemRef ref = new ItemRef(item.questionId(), 1);

  private CatalogQuestion question(CatalogQuestion.Eligibility eligibility) {
    return new CatalogQuestion(item.questionId(), 1, 1, eligibility, null);
  }

  private void allow() {
    when(permissions.has(tenant, "ASSESSMENT_MANAGE")).thenReturn(true);
  }

  @Test
  void authorizationAndMissingAssessment() {
    assertThatThrownBy(() -> service.replace(tenant, id, 0, List.of()))
        .isInstanceOfSatisfying(
            AssessmentPolicyException.class,
            e -> assertThat(e.error()).isEqualTo(AssessmentPolicyError.ASSESSMENT_ACCESS_DENIED));
    verifyNoInteractions(store, catalog);
    allow();
    assertThatThrownBy(() -> service.replace(tenant, id, 0, List.of()))
        .isInstanceOfSatisfying(
            AssessmentPolicyException.class,
            e -> assertThat(e.error()).isEqualTo(AssessmentPolicyError.ASSESSMENT_NOT_FOUND));
    assertThatThrownBy(() -> service.replace(tenant, id, -1, List.of()))
        .isInstanceOfSatisfying(
            AssessmentPolicyException.class,
            e -> assertThat(e.field()).isEqualTo("expectedItemsVersion"));
  }

  @Test
  void mapsEveryEligibilityAndField() {
    allow();
    when(store.findForUpdate(tenant, id))
        .thenReturn(Optional.of(new AssessmentComposition(id, tenant.tenantId(), 0, List.of())));
    for (CatalogQuestion.Eligibility eligibility : CatalogQuestion.Eligibility.values()) {
      if (eligibility == CatalogQuestion.Eligibility.ELIGIBLE) continue;
      when(catalog.resolve(tenant, List.of(ref), Set.of(ref)))
          .thenReturn(List.of(question(eligibility)));
      assertThatThrownBy(() -> service.replace(tenant, id, 0, List.of(item)))
          .isInstanceOfSatisfying(
              AssessmentPolicyException.class,
              e -> {
                assertThat(e.error().name()).isEqualTo("ASSESSMENT_ITEM_" + eligibility.name());
                assertThat(e.field())
                    .isEqualTo(
                        "items.0."
                            + (eligibility == CatalogQuestion.Eligibility.VERSION_OUTDATED
                                ? "questionVersion"
                                : "questionId"));
              });
    }
    verify(store, never()).replace(any(), anyInt(), any(), any(), any());
  }

  @Test
  void saveRequiresCurrentOnlyForNewReferencesAndReplayDoesNotWrite() {
    allow();
    AssessmentComposition empty = new AssessmentComposition(id, tenant.tenantId(), 0, List.of());
    when(store.findForUpdate(tenant, id)).thenReturn(Optional.of(empty));
    when(catalog.resolve(tenant, List.of(ref), Set.of(ref)))
        .thenReturn(List.of(question(CatalogQuestion.Eligibility.ELIGIBLE)));
    assertThat(service.replace(tenant, id, 0, List.of(item)).changed()).isTrue();
    verify(store).replace(eq(tenant), eq(0), any(), eq(tenant.accountId()), eq(clock.instant()));
    clearInvocations(store);
    when(store.findForUpdate(tenant, id))
        .thenReturn(
            Optional.of(new AssessmentComposition(id, tenant.tenantId(), 1, List.of(item))));
    when(catalog.resolve(tenant, List.of(ref), Set.of()))
        .thenReturn(List.of(question(CatalogQuestion.Eligibility.ELIGIBLE)));
    assertThat(service.replace(tenant, id, 0, List.of(item)).changed()).isFalse();
    verify(store, never()).replace(any(), anyInt(), any(), any(), any());
  }

  @Test
  void reviewerSeesTotalsButUnavailableContentIsRedacted() {
    when(permissions.has(tenant, "ASSESSMENT_REVIEW")).thenReturn(true);
    when(store.find(tenant, id))
        .thenReturn(
            Optional.of(new AssessmentComposition(id, tenant.tenantId(), 1, List.of(item))));
    when(catalog.resolve(tenant, List.of(ref), Set.of()))
        .thenReturn(List.of(question(CatalogQuestion.Eligibility.NOT_FOUND)));
    CompositionView view = service.get(tenant, id);
    assertThat(view.itemCount()).isEqualTo(1);
    assertThat(view.totalPoints()).isEqualByComparingTo("1.00");
    assertThat(view.items().getFirst().question().question()).isNull();
    assertThat(view.totalExpectedTimeSeconds()).isZero();
  }
}
