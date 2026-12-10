package com.ems.teachmate.assessment.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.assessment.application.port.out.AssessmentReader;
import com.ems.teachmate.assessment.application.port.out.AssessmentWriter;
import com.ems.teachmate.assessment.application.query.AssessmentCursor;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyError;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.AssessmentEntity;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.PolicySnapshotEntity;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.mapper.PolicySnapshotMapper;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.repository.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.persistence.EntityManager;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaAssessmentStore implements AssessmentReader, AssessmentWriter {
  private final AssessmentRepository assessments;
  private final PolicySnapshotRepository snapshots;
  private final PolicySnapshotMapper mapper;
  private final EntityManager entityManager;

  @Override
  public List<Assessment> findPage(TenantContext tenant, AssessmentCursor after, int limit) {
    List<AssessmentEntity> page =
        after == null
            ? assessments.findFirstPage(tenant.tenantId(), limit)
            : assessments.findPageAfter(tenant.tenantId(), after.title(), after.id(), limit);
    if (page.isEmpty()) return List.of();
    Map<UUID, PolicySnapshotEntity> current =
        snapshots
            .findCurrent(tenant.tenantId(), page.stream().map(AssessmentEntity::getId).toList())
            .stream()
            .collect(Collectors.toMap(PolicySnapshotEntity::getAssessmentId, Function.identity()));
    return page.stream()
        .map(
            entity ->
                mapper.toAssessment(
                    entity, mapper.toDomain(Objects.requireNonNull(current.get(entity.getId())))))
        .toList();
  }

  @Override
  public Optional<Assessment> find(TenantContext tenant, UUID id) {
    return assessments
        .findByIdAndWorkspaceId(id, tenant.tenantId())
        .map(entity -> domain(tenant, entity));
  }

  @Override
  public Optional<Assessment> findForUpdate(TenantContext tenant, UUID id) {
    return assessments.findLocked(id, tenant.tenantId()).map(entity -> domain(tenant, entity));
  }

  @Override
  public Optional<PolicySnapshot> snapshot(TenantContext tenant, UUID id, int version) {
    return snapshot(tenant.tenantId(), id, version);
  }

  @Override
  public Optional<PolicySnapshot> snapshot(UUID workspaceId, UUID id, int version) {
    return snapshots
        .findByWorkspaceIdAndAssessmentIdAndVersion(workspaceId, id, version)
        .map(mapper::toDomain);
  }

  @Override
  public boolean createIfAbsent(TenantContext tenant, Assessment assessment) {
    requireWorkspace(tenant, assessment);
    // Never merge: an ID owned by another workspace must not be overwritten.
    int inserted =
        assessments.insertIfAbsent(
            assessment.id(),
            tenant.tenantId(),
            assessment.title(),
            assessment.type().name(),
            assessment.status().name(),
            assessment.ownerId(),
            assessment.policySnapshot().version());
    if (inserted == 0) return false;
    appendSnapshot(assessment.policySnapshot());
    return true;
  }

  @Override
  public void update(TenantContext tenant, int previousVersion, Assessment assessment) {
    requireWorkspace(tenant, assessment);
    int updated =
        assessments.advance(
            assessment.id(),
            tenant.tenantId(),
            assessment.title(),
            assessment.type(),
            assessment.policySnapshot().version(),
            previousVersion);
    if (updated == 0)
      throw new AssessmentPolicyException(AssessmentPolicyError.POLICY_VERSION_CONFLICT, null);
    appendSnapshot(assessment.policySnapshot());
  }

  private void requireWorkspace(TenantContext tenant, Assessment assessment) {
    if (!tenant.tenantId().equals(assessment.workspaceId()))
      throw new AssessmentPolicyException(AssessmentPolicyError.ASSESSMENT_ACCESS_DENIED, null);
  }

  private void appendSnapshot(PolicySnapshot snapshot) {
    entityManager.persist(mapper.toEntity(snapshot));
    entityManager.flush();
  }

  private Assessment domain(TenantContext tenant, AssessmentEntity entity) {
    return mapper.toAssessment(
        entity, snapshot(tenant, entity.getId(), entity.getCurrentVersion()).orElseThrow());
  }
}
