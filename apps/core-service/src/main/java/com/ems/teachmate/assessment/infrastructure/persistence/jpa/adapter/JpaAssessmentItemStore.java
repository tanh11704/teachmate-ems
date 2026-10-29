package com.ems.teachmate.assessment.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.assessment.application.port.out.AssessmentItemStore;
import com.ems.teachmate.assessment.domain.exception.*;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.AssessmentEntity;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.mapper.AssessmentItemMapper;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.repository.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaAssessmentItemStore implements AssessmentItemStore {
  private final AssessmentRepository assessments;
  private final AssessmentItemRepository items;
  private final AssessmentItemMapper mapper;

  @Override
  public Optional<AssessmentComposition> find(TenantContext tenant, UUID assessmentId) {
    return assessments.findByIdAndWorkspaceId(assessmentId, tenant.tenantId()).map(this::load);
  }

  @Override
  public Optional<AssessmentComposition> findForUpdate(TenantContext tenant, UUID assessmentId) {
    return assessments.findLocked(assessmentId, tenant.tenantId()).map(this::load);
  }

  private AssessmentComposition load(AssessmentEntity entity) {
    return new AssessmentComposition(
        entity.getId(),
        entity.getWorkspaceId(),
        entity.getItemsVersion(),
        items
            .findByWorkspaceIdAndAssessmentIdOrderByPosition(
                entity.getWorkspaceId(), entity.getId())
            .stream()
            .map(mapper::toDomain)
            .toList(),
        entity.getStatus());
  }

  @Override
  public void replace(
      TenantContext tenant,
      int previousItemsVersion,
      AssessmentComposition next,
      UUID actor,
      Instant now) {
    if (assessments.advanceItems(
            next.assessmentId(), tenant.tenantId(), next.itemsVersion(), previousItemsVersion)
        != 1)
      throw new AssessmentPolicyException(
          AssessmentPolicyError.ASSESSMENT_ITEMS_VERSION_CONFLICT, "expectedItemsVersion");
    items.deleteItems(tenant.tenantId(), next.assessmentId());
    for (int i = 0; i < next.items().size(); i++)
      items.save(
          mapper.toEntity(
              next.items().get(i), tenant.tenantId(), next.assessmentId(), i + 1, actor, now));
    items.flush();
  }
}
