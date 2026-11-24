package com.ems.teachmate.assessment.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.assessment.application.port.out.*;
import com.ems.teachmate.assessment.application.query.BlueprintGeneration;
import com.ems.teachmate.assessment.domain.exception.*;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.*;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.mapper.AssessmentBlueprintMapper;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.repository.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaAssessmentBlueprintStore implements AssessmentBlueprintStore, BlueprintGenerationStore {
  private final AssessmentRepository assessments;
  private final AssessmentBlueprintRepository blueprints;
  private final AssessmentBlueprintCellRepository cells;
  private final BlueprintGenerationRepository generations;
  private final BlueprintGenerationCellRepository coverage;
  private final BlueprintGenerationItemRepository items;
  private final AssessmentBlueprintMapper mapper;

  public Optional<AssessmentBlueprint> find(TenantContext tenant, UUID id) {
    return assessments.findByIdAndWorkspaceId(id, tenant.tenantId()).map(this::load);
  }

  public Optional<AssessmentBlueprint> findForUpdate(TenantContext tenant, UUID id) {
    return assessments.findLocked(id, tenant.tenantId()).map(this::load);
  }

  private AssessmentBlueprint load(AssessmentEntity entity) {
    if (entity.getBlueprintVersion() == 0)
      return AssessmentBlueprint.empty(entity.getId(), entity.getWorkspaceId(), entity.getStatus());
    AssessmentBlueprintEntity saved =
        blueprints
            .findByWorkspaceIdAndAssessmentIdAndVersion(
                entity.getWorkspaceId(), entity.getId(), entity.getBlueprintVersion())
            .orElseThrow();
    return new AssessmentBlueprint(
        entity.getId(),
        entity.getWorkspaceId(),
        saved.getVersion(),
        saved.getPointsPerItem(),
        cells
            .findByWorkspaceIdAndAssessmentIdAndBlueprintVersionOrderByPosition(
                entity.getWorkspaceId(), entity.getId(), saved.getVersion())
            .stream()
            .map(mapper::cell)
            .toList(),
        entity.getStatus());
  }

  public void append(
      TenantContext tenant,
      int previousVersion,
      AssessmentBlueprint next,
      UUID actor,
      Instant now) {
    if (assessments.advanceBlueprint(
            next.assessmentId(), tenant.tenantId(), next.version(), previousVersion)
        != 1)
      throw new AssessmentPolicyException(
          AssessmentPolicyError.ASSESSMENT_BLUEPRINT_VERSION_CONFLICT, "expectedBlueprintVersion");
    blueprints.saveAndFlush(mapper.blueprintEntity(next, actor, now));
    for (int i = 0; i < next.cells().size(); i++)
      cells.save(
          mapper.cellEntity(
              next.cells().get(i), tenant.tenantId(), next.assessmentId(), next.version(), i + 1));
    cells.flush();
  }

  public Optional<BlueprintGeneration> findGeneration(TenantContext tenant, UUID id) {
    generations.lockGenerationId(id);
    return generations.findByWorkspaceIdAndId(tenant.tenantId(), id).map(this::loadGeneration);
  }

  public boolean existsElsewhere(UUID id, UUID workspaceId) {
    return generations.existsByIdAndWorkspaceIdNot(id, workspaceId);
  }

  public Optional<BlueprintGeneration> latest(TenantContext tenant, UUID assessmentId) {
    return generations
        .findFirstByWorkspaceIdAndAssessmentIdOrderByGeneratedAtDescIdDesc(
            tenant.tenantId(), assessmentId)
        .map(this::loadGeneration);
  }

  private BlueprintGeneration loadGeneration(BlueprintGenerationEntity entity) {
    return mapper.generation(
        entity,
        coverage.findRows(entity.getWorkspaceId(), entity.getId()).stream()
            .map(mapper::coverage)
            .toList(),
        items.findRows(entity.getWorkspaceId(), entity.getId()).stream()
            .map(mapper::item)
            .toList());
  }

  public void save(TenantContext tenant, BlueprintGeneration generation) {
    if (!tenant.tenantId().equals(generation.workspaceId()))
      throw new AssessmentPolicyException(AssessmentPolicyError.ASSESSMENT_NOT_FOUND, null);
    generations.saveAndFlush(mapper.generationEntity(generation));
    for (BlueprintGeneration.Cell cell : generation.cells())
      coverage.save(mapper.coverageEntity(cell, generation.id()));
    coverage.flush();
    for (BlueprintGeneration.Item item : generation.items())
      items.save(mapper.itemEntity(item, generation.id()));
    items.flush();
  }
}
