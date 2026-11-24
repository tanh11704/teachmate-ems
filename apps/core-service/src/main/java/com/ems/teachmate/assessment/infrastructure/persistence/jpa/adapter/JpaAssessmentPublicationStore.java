package com.ems.teachmate.assessment.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.assessment.application.port.out.*;
import com.ems.teachmate.assessment.domain.exception.*;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.*;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.mapper.AssessmentPublicationMapper;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.repository.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.persistence.EntityManager;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JpaAssessmentPublicationStore implements AssessmentPublicationStore {
  private final AssessmentPublicationRepository publications;
  private final AssessmentPublicationItemRepository items;
  private final AssessmentRepository assessments;
  private final AssessmentReader reader;
  private final AssessmentPublicationMapper mapper;
  private final EntityManager em;

  public void lockId(UUID id) {
    publications.lockId(id);
  }

  public Optional<AssessmentPublication> find(TenantContext tenant, UUID id) {
    return publications.findByWorkspaceIdAndId(tenant.tenantId(), id).map(e -> domain(tenant, e));
  }

  public Optional<AssessmentPublication> findByVersions(
      TenantContext tenant, UUID id, int policy, int version) {
    return publications
        .findByWorkspaceIdAndAssessmentIdAndPolicyVersionAndItemsVersion(
            tenant.tenantId(), id, policy, version)
        .map(e -> domain(tenant, e));
  }

  public Optional<AssessmentPublication> latest(TenantContext tenant, UUID id) {
    return publications
        .findFirstByWorkspaceIdAndAssessmentIdOrderByRevisionNumberDesc(tenant.tenantId(), id)
        .map(e -> domain(tenant, e));
  }

  public boolean existsElsewhere(UUID id, UUID workspaceId) {
    return publications.existsByIdAndWorkspaceIdNot(id, workspaceId);
  }

  public void save(TenantContext tenant, AssessmentPublication publication) {
    if (!tenant.tenantId().equals(publication.workspaceId()))
      throw new AssessmentPolicyException(AssessmentPolicyError.ASSESSMENT_ACCESS_DENIED, null);
    em.persist(mapper.toEntity(publication));
    for (int i = 0; i < publication.items().size(); i++)
      em.persist(
          mapper.itemEntity(
              publication.items().get(i), tenant.tenantId(), publication.id(), i + 1));
    em.flush();
  }

  public void markPublished(TenantContext tenant, UUID id) {
    assessments.markPublished(tenant.tenantId(), id);
  }

  private AssessmentPublication domain(TenantContext tenant, AssessmentPublicationEntity e) {
    return mapper.toDomain(
        e,
        reader.snapshot(tenant, e.getAssessmentId(), e.getPolicyVersion()).orElseThrow(),
        items
            .findByWorkspaceIdAndPublicationIdOrderByPosition(tenant.tenantId(), e.getId())
            .stream()
            .map(mapper::item)
            .toList());
  }
}
