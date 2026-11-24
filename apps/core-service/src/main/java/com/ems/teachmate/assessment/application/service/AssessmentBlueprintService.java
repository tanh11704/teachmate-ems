package com.ems.teachmate.assessment.application.service;

import com.ems.teachmate.assessment.application.port.in.AssessmentBlueprints;
import com.ems.teachmate.assessment.application.port.out.*;
import com.ems.teachmate.assessment.application.query.*;
import com.ems.teachmate.assessment.domain.exception.*;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.assessment.domain.model.BlueprintSelector.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AssessmentBlueprintService implements AssessmentBlueprints {
  private final AssessmentBlueprintStore blueprints;
  private final BlueprintGenerationStore generations;
  private final AssessmentItemStore items;
  private final QuestionCatalog catalog;
  private final ConceptLabels labels;
  private final AssessmentAuthorization authorization;
  private final Clock clock;
  private final SeedSource seeds;
  private final PlanFeatures planFeatures;

  @Override
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public BlueprintView get(TenantContext tenant, UUID assessmentId) {
    authorization.requireConfigurationRead(tenant);
    AssessmentBlueprint blueprint =
        blueprints.find(tenant, assessmentId).orElseThrow(AssessmentBlueprintService::notFound);
    return view(tenant, blueprint);
  }

  private BlueprintView view(TenantContext tenant, AssessmentBlueprint blueprint) {
    AssessmentComposition composition =
        items
            .find(tenant, blueprint.assessmentId())
            .orElseThrow(AssessmentBlueprintService::notFound);
    List<Integer> available = new ArrayList<>();
    try {
      for (List<CandidateRef> pool : catalog.candidates(tenant, blueprint.cells()))
        available.add(pool.size());
    } catch (AssessmentPolicyException exception) {
      if (exception.error() != AssessmentPolicyError.ASSESSMENT_ACCESS_DENIED) throw exception;
      for (int i = 0; i < blueprint.cells().size(); i++) available.add(null);
    }
    BlueprintGeneration latest = generations.latest(tenant, blueprint.assessmentId()).orElse(null);
    Set<UUID> ids = new HashSet<>();
    for (BlueprintCell cell : blueprint.cells()) ids.add(cell.conceptId());
    if (latest != null)
      for (BlueprintGeneration.Cell cell : latest.cells()) ids.add(cell.conceptId());
    return new BlueprintView(
        blueprint,
        composition.itemsVersion(),
        labels.visible(tenant, ids),
        Collections.unmodifiableList(available),
        latest);
  }

  @Override
  @Transactional
  public SaveResult save(
      TenantContext tenant,
      UUID assessmentId,
      int expectedVersion,
      BigDecimal pointsPerItem,
      List<BlueprintCell> cells) {
    authorization.requireManage(tenant);
    planFeatures.requireIncluded(tenant.tenantId());
    AssessmentBlueprint current =
        blueprints
            .findForUpdate(tenant, assessmentId)
            .orElseThrow(AssessmentBlueprintService::notFound);
    AssessmentBlueprint.Revision revision = current.revise(expectedVersion, pointsPerItem, cells);
    Map<UUID, ConceptLabel> visible =
        labels.visible(tenant, cells.stream().map(BlueprintCell::conceptId).toList());
    for (int i = 0; i < cells.size(); i++)
      if (!visible.containsKey(cells.get(i).conceptId()))
        throw new AssessmentPolicyException(
            AssessmentPolicyError.ASSESSMENT_BLUEPRINT_CONCEPT_INVALID,
            "cells." + i + ".conceptId");
    if (revision.changed())
      blueprints.append(
          tenant, current.version(), revision.blueprint(), tenant.accountId(), clock.instant());
    return new SaveResult(view(tenant, revision.blueprint()), revision.changed());
  }

  @Override
  @Transactional
  public GenerationResult generate(
      TenantContext tenant,
      UUID assessmentId,
      UUID generationId,
      int blueprintVersion,
      int expectedItemsVersion,
      Long seed) {
    authorization.requireManage(tenant);
    planFeatures.requireIncluded(tenant.tenantId());
    AssessmentBlueprint blueprint =
        blueprints
            .findForUpdate(tenant, assessmentId)
            .orElseThrow(AssessmentBlueprintService::notFound);
    BlueprintGeneration previous = generations.findGeneration(tenant, generationId).orElse(null);
    if (previous != null) {
      if (!previous.assessmentId().equals(assessmentId)
          || previous.blueprintVersion() != blueprintVersion
          || previous.baseItemsVersion() != expectedItemsVersion
          || (seed == null
              ? !previous.seedSource().equals("SERVER")
              : !previous.seedSource().equals("CLIENT") || previous.seed() != seed))
        throw new AssessmentPolicyException(
            AssessmentPolicyError.BLUEPRINT_GENERATION_CONFLICT, null);
      // Revalidate permission, even for an idempotent replay.
      catalog.candidates(tenant, List.of());
      return result(tenant, previous, false);
    }
    if (generations.existsElsewhere(generationId, tenant.tenantId())) throw notFound();
    if (!blueprint.status().editable())
      throw new AssessmentPolicyException(AssessmentPolicyError.ASSESSMENT_NOT_EDITABLE, null);
    if (blueprint.version() == 0 || blueprint.version() != blueprintVersion)
      throw new AssessmentPolicyException(
          AssessmentPolicyError.ASSESSMENT_BLUEPRINT_VERSION_CONFLICT, "blueprintVersion");
    if (seed != null && (seed < 0 || seed > 9007199254740991L))
      throw new AssessmentPolicyException(
          AssessmentPolicyError.INVALID_ASSESSMENT_BLUEPRINT, "seed");
    AssessmentComposition current =
        items.findForUpdate(tenant, assessmentId).orElseThrow(AssessmentBlueprintService::notFound);
    if (current.itemsVersion() != expectedItemsVersion)
      throw new AssessmentPolicyException(
          AssessmentPolicyError.ASSESSMENT_ITEMS_VERSION_CONFLICT, "expectedItemsVersion");
    List<List<CandidateRef>> pools = catalog.candidates(tenant, blueprint.cells());
    long actualSeed = seed == null ? seeds.next() : seed;
    Selection selection = new BlueprintSelector().select(blueprint.cells(), pools, actualSeed);
    List<ItemRef> refs =
        selection.items().stream()
            .map(i -> new ItemRef(i.ref().questionId(), i.ref().version()))
            .toList();
    List<CatalogQuestion> resolved = catalog.resolve(tenant, refs, Set.copyOf(refs));
    if (resolved.size() != refs.size()
        || resolved.stream().anyMatch(q -> q.eligibility() != CatalogQuestion.Eligibility.ELIGIBLE))
      throw new AssessmentPolicyException(AssessmentPolicyError.ASSESSMENT_ITEM_NOT_READY, null);
    Integer resultVersion = null;
    if (selection.shortfall() == 0) {
      List<AssessmentItem> next =
          refs.stream()
              .map(
                  ref ->
                      new AssessmentItem(
                          ref.questionId(), ref.version(), blueprint.pointsPerItem()))
              .toList();
      AssessmentComposition.Revision revision = current.replace(expectedItemsVersion, next);
      items.replace(
          tenant,
          expectedItemsVersion,
          revision.composition(),
          tenant.accountId(),
          clock.instant());
      resultVersion = revision.composition().itemsVersion();
    }
    List<BlueprintGeneration.Cell> coverage = new ArrayList<>();
    for (int i = 0; i < blueprint.cells().size(); i++) {
      BlueprintCell cell = blueprint.cells().get(i);
      CellCoverage counts = selection.cells().get(i);
      coverage.add(
          new BlueprintGeneration.Cell(
              i + 1,
              cell.conceptId(),
              cell.level(),
              counts.requested(),
              counts.available(),
              counts.selected(),
              counts.shortfall()));
    }
    List<BlueprintGeneration.Item> chosen = new ArrayList<>();
    for (int i = 0; i < selection.items().size(); i++) {
      SelectedItem item = selection.items().get(i);
      chosen.add(
          new BlueprintGeneration.Item(
              i + 1, item.cellPosition(), item.ref().questionId(), item.ref().version()));
    }
    BlueprintGeneration generation =
        new BlueprintGeneration(
            generationId,
            tenant.tenantId(),
            assessmentId,
            blueprintVersion,
            actualSeed,
            seed == null ? "SERVER" : "CLIENT",
            BlueprintSelector.ALGORITHM,
            selection.shortfall() == 0 ? "APPLIED" : "INCOMPLETE",
            blueprint.totalQuestionCount(),
            chosen.size(),
            selection.shortfall(),
            BlueprintSelector.fingerprint(blueprintVersion, actualSeed, blueprint.cells(), pools),
            expectedItemsVersion,
            resultVersion,
            tenant.accountId(),
            clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS),
            coverage,
            chosen);
    generations.save(tenant, generation);
    return result(tenant, generation, true);
  }

  private GenerationResult result(
      TenantContext tenant, BlueprintGeneration generation, boolean created) {
    return new GenerationResult(
        generation,
        labels.visible(
            tenant, generation.cells().stream().map(BlueprintGeneration.Cell::conceptId).toList()),
        created);
  }

  private static AssessmentPolicyException notFound() {
    return new AssessmentPolicyException(AssessmentPolicyError.ASSESSMENT_NOT_FOUND, null);
  }
}
