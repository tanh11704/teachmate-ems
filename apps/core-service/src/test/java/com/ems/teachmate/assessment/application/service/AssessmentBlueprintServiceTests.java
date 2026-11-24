package com.ems.teachmate.assessment.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.assessment.application.port.out.*;
import com.ems.teachmate.assessment.application.query.*;
import com.ems.teachmate.assessment.domain.exception.*;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.assessment.domain.model.BlueprintSelector.CandidateRef;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AssessmentBlueprintServiceTests {
  private final TenantContext tenant =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "blueprint-test");
  private final UUID id = UUID.randomUUID(),
      generationId = UUID.randomUUID(),
      questionId = UUID.randomUUID(),
      conceptId = UUID.randomUUID();
  private final AssessmentBlueprintStore blueprints = mock(AssessmentBlueprintStore.class);
  private final BlueprintGenerationStore generations = mock(BlueprintGenerationStore.class);
  private final AssessmentItemStore items = mock(AssessmentItemStore.class);
  private final QuestionCatalog catalog = mock(QuestionCatalog.class);
  private final ConceptLabels labels = mock(ConceptLabels.class);
  private final WorkspacePermissions permissions = mock(WorkspacePermissions.class);
  private final SeedSource seeds = () -> 77;
  private final Clock clock = Clock.fixed(Instant.parse("2026-11-13T01:00:00Z"), ZoneOffset.UTC);
  private final AssessmentBlueprintService service =
      new AssessmentBlueprintService(
          blueprints,
          generations,
          items,
          catalog,
          labels,
          new AssessmentAuthorization(permissions),
          clock,
          seeds,
          mock(PlanFeatures.class));
  private final BlueprintCell cell = new BlueprintCell(conceptId, BlueprintLevel.NHAN_BIET, 1);

  private AssessmentBlueprint blueprint(int count) {
    return new AssessmentBlueprint(
        id,
        tenant.tenantId(),
        1,
        new BigDecimal("1.25"),
        List.of(new BlueprintCell(conceptId, BlueprintLevel.NHAN_BIET, count)),
        AssessmentStatus.DRAFT);
  }

  @BeforeEach
  void setup() {
    when(permissions.has(tenant, "ASSESSMENT_MANAGE")).thenReturn(true);
    when(blueprints.findForUpdate(tenant, id)).thenReturn(Optional.of(blueprint(1)));
    when(blueprints.find(tenant, id)).thenReturn(Optional.of(blueprint(1)));
    when(items.findForUpdate(tenant, id))
        .thenReturn(Optional.of(new AssessmentComposition(id, tenant.tenantId(), 0, List.of())));
    when(items.find(tenant, id))
        .thenReturn(Optional.of(new AssessmentComposition(id, tenant.tenantId(), 0, List.of())));
    when(catalog.candidates(tenant, List.of(cell)))
        .thenReturn(List.of(List.of(new CandidateRef(questionId, 2))));
    when(catalog.resolve(eq(tenant), anyList(), anySet()))
        .thenReturn(
            List.of(
                new CatalogQuestion(questionId, 2, 2, CatalogQuestion.Eligibility.ELIGIBLE, null)));
    when(labels.visible(eq(tenant), anyCollection()))
        .thenReturn(Map.of(conceptId, new ConceptLabel("Đạo hàm", "Toán", "Chương", "Bài")));
  }

  private BlueprintGeneration saved() {
    ArgumentCaptor<BlueprintGeneration> saved = ArgumentCaptor.forClass(BlueprintGeneration.class);
    verify(generations).save(eq(tenant), saved.capture());
    return saved.getValue();
  }

  @Test
  void appliedReplacesDraftWithUniformPointsAndAudit() {
    assertThat(service.generate(tenant, id, generationId, 1, 0, 42L).created()).isTrue();
    ArgumentCaptor<AssessmentComposition> composition =
        ArgumentCaptor.forClass(AssessmentComposition.class);
    verify(items)
        .replace(
            eq(tenant), eq(0), composition.capture(), eq(tenant.accountId()), eq(clock.instant()));
    assertThat(composition.getValue().itemsVersion()).isEqualTo(1);
    assertThat(composition.getValue().items())
        .containsExactly(new AssessmentItem(questionId, 2, new BigDecimal("1.25")));
    BlueprintGeneration run = saved();
    assertThat(run.status()).isEqualTo("APPLIED");
    assertThat(run.seed()).isEqualTo(42);
    assertThat(run.candidateFingerprint()).hasSize(64);
  }

  @Test
  void incompleteStoresCoverageWithoutChangingDraft() {
    when(blueprints.findForUpdate(tenant, id)).thenReturn(Optional.of(blueprint(2)));
    when(catalog.candidates(tenant, blueprint(2).cells()))
        .thenReturn(List.of(List.of(new CandidateRef(questionId, 2))));
    service.generate(tenant, id, generationId, 1, 0, null);
    BlueprintGeneration run = saved();
    assertThat(run.status()).isEqualTo("INCOMPLETE");
    assertThat(run.shortfall()).isEqualTo(1);
    assertThat(run.resultItemsVersion()).isNull();
    assertThat(run.seed()).isEqualTo(77);
    assertThat(run.seedSource()).isEqualTo("SERVER");
    verify(items, never()).replace(any(), anyInt(), any(), any(), any());
  }

  @Test
  void staleVersionsDoNotWrite() {
    assertError(
        () -> service.generate(tenant, id, generationId, 2, 0, 42L),
        AssessmentPolicyError.ASSESSMENT_BLUEPRINT_VERSION_CONFLICT);
    assertError(
        () -> service.generate(tenant, id, generationId, 1, 2, 42L),
        AssessmentPolicyError.ASSESSMENT_ITEMS_VERSION_CONFLICT);
    verify(generations, never()).save(any(), any());
    verify(items, never()).replace(any(), anyInt(), any(), any(), any());
  }

  @Test
  void replayMatchesAssessmentVersionItemsAndSeedSourceWithoutWrites() {
    service.generate(tenant, id, generationId, 1, 0, 42L);
    BlueprintGeneration previous = saved();
    when(generations.findGeneration(tenant, generationId)).thenReturn(Optional.of(previous));
    clearInvocations(items, generations);
    assertThat(service.generate(tenant, id, generationId, 1, 0, 42L).created()).isFalse();
    verify(generations, never()).save(any(), any());
    verify(items, never()).replace(any(), anyInt(), any(), any(), any());
    assertError(
        () -> service.generate(tenant, id, generationId, 1, 0, 43L),
        AssessmentPolicyError.BLUEPRINT_GENERATION_CONFLICT);
    assertError(
        () -> service.generate(tenant, id, generationId, 1, 0, null),
        AssessmentPolicyError.BLUEPRINT_GENERATION_CONFLICT);
  }

  @Test
  void missingContentPermissionBlocksGenerationButGetHidesAvailability() {
    when(catalog.candidates(eq(tenant), anyList()))
        .thenThrow(
            new AssessmentPolicyException(AssessmentPolicyError.ASSESSMENT_ACCESS_DENIED, null));
    assertError(
        () -> service.generate(tenant, id, generationId, 1, 0, 42L),
        AssessmentPolicyError.ASSESSMENT_ACCESS_DENIED);
    assertThat(service.get(tenant, id).availableCounts()).containsExactly((Integer) null);
    verify(generations, never()).save(any(), any());
  }

  @Test
  void unknownConceptRejectedWithIndexedField() {
    when(labels.visible(eq(tenant), anyCollection())).thenReturn(Map.of());
    assertThatThrownBy(() -> service.save(tenant, id, 1, BigDecimal.ONE, List.of(cell)))
        .isInstanceOfSatisfying(
            AssessmentPolicyException.class,
            error -> {
              assertThat(error.error())
                  .isEqualTo(AssessmentPolicyError.ASSESSMENT_BLUEPRINT_CONCEPT_INVALID);
              assertThat(error.field()).isEqualTo("cells.0.conceptId");
            });
    verify(blueprints, never()).append(any(), anyInt(), any(), any(), any());
  }

  @Test
  void noManagePermissionDoesNotReadOrWriteResources() {
    when(permissions.has(tenant, "ASSESSMENT_MANAGE")).thenReturn(false);
    assertError(
        () -> service.generate(tenant, id, generationId, 1, 0, 42L),
        AssessmentPolicyError.ASSESSMENT_ACCESS_DENIED);
    verifyNoInteractions(blueprints, generations, items, catalog);
  }

  @Test
  void foreignGenerationIdIsHiddenAndPublishedCanGenerate() {
    when(generations.existsElsewhere(generationId, tenant.tenantId())).thenReturn(true);
    assertError(
        () -> service.generate(tenant, id, generationId, 1, 0, 42L),
        AssessmentPolicyError.ASSESSMENT_NOT_FOUND);
    when(generations.existsElsewhere(generationId, tenant.tenantId())).thenReturn(false);
    when(blueprints.findForUpdate(tenant, id))
        .thenReturn(
            Optional.of(
                new AssessmentBlueprint(
                    id,
                    tenant.tenantId(),
                    1,
                    BigDecimal.ONE,
                    List.of(cell),
                    AssessmentStatus.PUBLISHED)));
    assertThat(service.generate(tenant, id, generationId, 1, 0, 42L).created()).isTrue();
  }

  @Test
  void staleCandidateFailsBeforeAnyItemOrGenerationWrite() {
    when(catalog.resolve(eq(tenant), anyList(), anySet()))
        .thenReturn(
            List.of(
                new CatalogQuestion(
                    questionId, 2, 3, CatalogQuestion.Eligibility.VERSION_OUTDATED, null)));
    assertError(
        () -> service.generate(tenant, id, generationId, 1, 0, 42L),
        AssessmentPolicyError.ASSESSMENT_ITEM_NOT_READY);
    verify(generations, never()).save(any(), any());
    verify(items, never()).replace(any(), anyInt(), any(), any(), any());
  }

  @Test
  void normalizesAuditTimeToDatabasePrecisionForExactReplay() {
    Clock nanos = Clock.fixed(Instant.parse("2026-11-13T01:00:00.123456789Z"), ZoneOffset.UTC);
    AssessmentBlueprintService precise =
        new AssessmentBlueprintService(
            blueprints,
            generations,
            items,
            catalog,
            labels,
            new AssessmentAuthorization(permissions),
            nanos,
            seeds,
            mock(PlanFeatures.class));
    precise.generate(tenant, id, generationId, 1, 0, 42L);
    assertThat(saved().generatedAt()).isEqualTo(Instant.parse("2026-11-13T01:00:00.123456Z"));
  }

  private void assertError(Runnable action, AssessmentPolicyError expected) {
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(
            AssessmentPolicyException.class,
            error -> assertThat(error.error()).isEqualTo(expected));
  }
}
