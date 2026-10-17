package com.ems.teachmate.assessment.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.assessment.application.port.out.AssessmentStore;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyError;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.AssessmentEntity;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.mapper.PolicySnapshotMapper;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.repository.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.persistence.EntityManager;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaAssessmentStore implements AssessmentStore {
  private final AssessmentRepository assessments;
  private final PolicySnapshotRepository snapshots;
  private final PolicySnapshotMapper mapper;
  private final EntityManager entityManager;

  @Override
  public List<Assessment> findAll(TenantContext tenant) {
    return assessments.findByWorkspaceIdOrderByTitleAsc(tenant.tenantId()).stream()
        .map(a -> domain(tenant, a))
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
    return snapshots
        .findByWorkspaceIdAndAssessmentIdAndVersion(tenant.tenantId(), id, version)
        .map(mapper::toDomain);
  }

  @Override
  public Assessment create(TenantContext tenant, Assessment assessment) {
    requireWorkspace(tenant, assessment);
    AssessmentEntity entity = new AssessmentEntity();
    entity.setId(assessment.id());
    entity.setWorkspaceId(tenant.tenantId());
    entity.setTitle(assessment.title());
    entity.setCurrentVersion(assessment.policySnapshot().version());
    try {
      // Persist, never merge: a colliding ID must not overwrite another workspace.
      entityManager.persist(entity);
      assessments.flush();
    } catch (DataIntegrityViolationException | ConstraintViolationException exception) {
      if (violatesConstraint(exception, "assessments_pkey"))
        throw new AssessmentPolicyException(
            AssessmentPolicyError.ASSESSMENT_NOT_FOUND, null, "Không tìm thấy đề.");
      throw exception;
    }
    appendSnapshot(assessment.policySnapshot());
    return assessment;
  }

  @Override
  public Assessment update(TenantContext tenant, Assessment assessment) {
    requireWorkspace(tenant, assessment);
    AssessmentEntity entity =
        assessments
            .findLocked(assessment.id(), tenant.tenantId())
            .orElseThrow(
                () ->
                    new AssessmentPolicyException(
                        AssessmentPolicyError.ASSESSMENT_NOT_FOUND, null, "Không tìm thấy đề."));
    entity.setTitle(assessment.title());
    entity.setCurrentVersion(assessment.policySnapshot().version());
    assessments.flush();
    appendSnapshot(assessment.policySnapshot());
    return assessment;
  }

  private void requireWorkspace(TenantContext tenant, Assessment assessment) {
    if (!tenant.tenantId().equals(assessment.workspaceId()))
      throw new AssessmentPolicyException(
          AssessmentPolicyError.ASSESSMENT_ACCESS_DENIED, null, "Không có quyền truy cập đề.");
  }

  private void appendSnapshot(PolicySnapshot snapshot) {
    entityManager.persist(mapper.toEntity(snapshot));
    entityManager.flush();
  }

  private boolean violatesConstraint(Throwable exception, String constraint) {
    for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
      if (cause instanceof ConstraintViolationException violation
          && constraint.equals(violation.getConstraintName())) return true;
    }
    return false;
  }

  private Assessment domain(TenantContext tenant, AssessmentEntity entity) {
    return mapper.toAssessment(
        entity, snapshot(tenant, entity.getId(), entity.getCurrentVersion()).orElseThrow());
  }
}
