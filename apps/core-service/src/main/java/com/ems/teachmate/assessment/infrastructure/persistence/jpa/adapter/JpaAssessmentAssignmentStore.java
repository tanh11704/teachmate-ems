package com.ems.teachmate.assessment.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.assessment.application.port.in.AttemptStartSource.AssignmentEvidenceContext;
import com.ems.teachmate.assessment.application.port.out.AssessmentAssignmentStore;
import com.ems.teachmate.assessment.domain.exception.*;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.*;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.mapper.AssessmentAssignmentMapper;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.repository.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.persistence.EntityManager;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JpaAssessmentAssignmentStore implements AssessmentAssignmentStore {
  private final AssessmentAssignmentRepository assignments;
  private final AssessmentAssignmentRecipientRepository recipients;
  private final AssessmentAssignmentConceptRepository concepts;
  private final AssessmentAssignmentMapper mapper;
  private final EntityManager em;

  @Override
  public void lockId(UUID id) {
    assignments.lockId(id);
  }

  @Override
  public Optional<AssessmentAssignment> find(TenantContext t, UUID id) {
    return assignments.findByWorkspaceIdAndId(t.tenantId(), id).map(this::domain);
  }

  @Override
  public Optional<AssignmentEvidenceContext> evidenceContext(UUID workspaceId, UUID id) {
    return assignments
        .findByWorkspaceIdAndId(workspaceId, id)
        .map(a -> new AssignmentEvidenceContext(a.getClassroomId(), a.getKind().name()));
  }

  @Override
  public Optional<AssessmentAssignment> findRecipient(UUID student, UUID id) {
    return assignments.findRecipient(student, id).map(this::domain);
  }

  @Override
  public boolean existsElsewhere(UUID id, UUID workspace) {
    return assignments.existsByIdAndWorkspaceIdNot(id, workspace);
  }

  @Override
  public List<AssessmentAssignment> findForAssessment(TenantContext t, UUID id) {
    List<AssessmentAssignmentEntity> rows =
        assignments.findByWorkspaceIdAndAssessmentIdOrderByAssignedAtDesc(t.tenantId(), id);
    if (rows.isEmpty()) return List.of();
    List<UUID> ids = rows.stream().map(AssessmentAssignmentEntity::getId).toList();
    Map<UUID, List<AssessmentAssignmentRecipientEntity>> recipientRows =
        recipients
            .findByWorkspaceIdAndAssignmentIdInOrderByAssignmentIdAscPositionAsc(t.tenantId(), ids)
            .stream()
            .collect(Collectors.groupingBy(AssessmentAssignmentRecipientEntity::getAssignmentId));
    Map<UUID, List<AssessmentAssignmentConceptEntity>> conceptRows =
        concepts
            .findByWorkspaceIdAndAssignmentIdInOrderByAssignmentIdAscPositionAsc(t.tenantId(), ids)
            .stream()
            .collect(Collectors.groupingBy(AssessmentAssignmentConceptEntity::getAssignmentId));
    return rows.stream()
        .map(
            e ->
                mapper.toDomain(
                    e,
                    recipientRows.getOrDefault(e.getId(), List.of()).stream()
                        .map(mapper::recipient)
                        .toList(),
                    conceptRows.getOrDefault(e.getId(), List.of()).stream()
                        .map(AssessmentAssignmentConceptEntity::getConceptId)
                        .toList()))
        .toList();
  }

  @Override
  public Set<UUID> existingRecipients(TenantContext t, UUID id, Collection<UUID> students) {
    return students.isEmpty()
        ? Set.of()
        : recipients.existingRecipients(t.tenantId(), id, students);
  }

  @Override
  public void save(TenantContext t, AssessmentAssignment a) {
    if (!t.tenantId().equals(a.workspaceId()))
      throw new AssessmentPolicyException(AssessmentPolicyError.ASSESSMENT_ACCESS_DENIED, null);
    try {
      em.persist(mapper.toEntity(a));
      for (int i = 0; i < a.recipients().size(); i++)
        em.persist(
            mapper.recipientEntity(
                a.recipients().get(i), t.tenantId(), a.id(), a.assessmentId(), i));
      for (int i = 0; i < a.conceptIds().size(); i++)
        em.persist(mapper.conceptEntity(t.tenantId(), a.id(), a.conceptIds().get(i), i));
      em.flush();
    } catch (RuntimeException e) {
      Throwable cause = e;
      while (cause != null) {
        if (cause instanceof org.hibernate.exception.ConstraintViolationException violation
            && "assignment_unique_recipient".equals(violation.getConstraintName()))
          // The assessment row lock prevents this race between supported writers.
          // A constraint failure from an external writer reports all candidate recipients;
          // never query again inside the failed transaction.
          throw AssignmentRecipientsException.duplicate(
              a.targetType(),
              a.recipients(),
              a.recipients().stream()
                  .map(AssessmentAssignment.Recipient::studentId)
                  .collect(Collectors.toSet()));
        cause = cause.getCause();
      }
      throw e;
    }
  }

  private AssessmentAssignment domain(AssessmentAssignmentEntity e) {
    return mapper.toDomain(
        e,
        recipients
            .findByWorkspaceIdAndAssignmentIdOrderByPosition(e.getWorkspaceId(), e.getId())
            .stream()
            .map(mapper::recipient)
            .toList(),
        concepts
            .findByWorkspaceIdAndAssignmentIdOrderByPosition(e.getWorkspaceId(), e.getId())
            .stream()
            .map(AssessmentAssignmentConceptEntity::getConceptId)
            .toList());
  }
}
