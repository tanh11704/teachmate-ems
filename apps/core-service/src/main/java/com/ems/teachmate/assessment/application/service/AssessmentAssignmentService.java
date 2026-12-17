package com.ems.teachmate.assessment.application.service;

import com.ems.teachmate.assessment.application.port.in.AssignAssessment;
import com.ems.teachmate.assessment.application.port.out.*;
import com.ems.teachmate.assessment.application.query.AssignmentView;
import com.ems.teachmate.assessment.application.query.DiagnosticScopeView;
import com.ems.teachmate.assessment.application.query.ItemRef;
import com.ems.teachmate.assessment.domain.exception.*;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.classroom.application.query.CurrentEnrollment;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AssessmentAssignmentService implements AssignAssessment {
  private final AssessmentWriter writer;
  private final AssessmentReader reader;
  private final AssessmentPublicationStore publications;
  private final AssessmentAssignmentStore assignments;
  private final ClassroomRecipients classrooms;
  private final ConceptLabels concepts;
  private final PublishedItemConcepts publishedItemConcepts;
  private final AssessmentAuthorization authorization;
  private final AssessmentAssignedEvents events;
  private final Clock clock;

  @Override
  @Transactional(timeout = 5)
  public Result assign(TenantContext tenant, UUID assessment, UUID id, AssignCommand c) {
    authorization.requireAssign(tenant);
    classrooms.requireManageable(tenant, c.classroomId());
    writer
        .findForUpdate(tenant, assessment)
        .orElseThrow(() -> error(AssessmentPolicyError.ASSESSMENT_NOT_FOUND, null));
    assignments.lockId(id);
    AssessmentAssignment replay = assignments.find(tenant, id).orElse(null);
    if (replay != null) {
      if (!replay.matchesRequest(
          assessment,
          c.publicationId(),
          c.classroomId(),
          c.kind(),
          c.targetType(),
          c.groupLabel(),
          c.opensAt(),
          c.closesAt(),
          c.enrollmentIds(),
          c.conceptIds(),
          c.conceptsConfirmed())) throw error(AssessmentPolicyError.ASSIGNMENT_CONFLICT, null);
      return new Result(replay, false);
    }
    if (assignments.existsElsewhere(id, tenant.tenantId()))
      throw error(AssessmentPolicyError.ASSIGNMENT_NOT_FOUND, null);
    AssessmentPublication p =
        publications
            .find(tenant, c.publicationId())
            .filter(a -> a.assessmentId().equals(assessment))
            .orElseThrow(() -> error(AssessmentPolicyError.ASSIGNMENT_PUBLICATION_NOT_FOUND, null));
    Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
    AssessmentPolicy policy = p.policySnapshot().policy();
    if (c.opensAt() == null || policy.opensAt() != null && c.opensAt().isBefore(policy.opensAt()))
      throw error(AssessmentPolicyError.ASSIGNMENT_WINDOW_INVALID, "opensAt");
    if (c.closesAt() == null
        || !c.closesAt().isAfter(c.opensAt())
        || !c.closesAt().isAfter(now)
        || policy.closesAt() != null && c.closesAt().isAfter(policy.closesAt()))
      throw error(AssessmentPolicyError.ASSIGNMENT_WINDOW_INVALID, "closesAt");
    AssessmentAssignment.validateGroupLabel(c.targetType(), c.groupLabel());
    if (c.kind() == AssignmentKind.SUPPLEMENTARY) {
      if (c.targetType() == AssignmentTargetType.CLASSROOM)
        throw error(AssessmentPolicyError.ASSIGNMENT_TARGET_INVALID, "targetType");
      if (!c.conceptsConfirmed()
          || c.conceptIds().isEmpty()
          || c.conceptIds().size() > 100
          || new HashSet<>(c.conceptIds()).size() != c.conceptIds().size())
        throw error(AssessmentPolicyError.ASSIGNMENT_CONCEPTS_REQUIRED, "conceptIds");
    } else if (c.conceptsConfirmed() || !c.conceptIds().isEmpty())
      throw error(AssessmentPolicyError.ASSIGNMENT_CONCEPTS_NOT_ALLOWED, "conceptIds");
    if (classrooms.isArchived(tenant, c.classroomId()))
      throw error(AssessmentPolicyError.ASSIGNMENT_CLASSROOM_ARCHIVED, null);
    List<AssessmentAssignment.Recipient> recipients;
    if (c.targetType() == AssignmentTargetType.CLASSROOM) {
      if (!c.enrollmentIds().isEmpty())
        throw error(AssessmentPolicyError.ASSIGNMENT_RECIPIENT_NOT_ELIGIBLE, "enrollmentIds");
      recipients =
          classrooms.currentEnrollments(tenant, c.classroomId()).stream()
              .map(e -> new AssessmentAssignment.Recipient(e.enrollmentId(), e.studentId()))
              .toList();
      if (recipients.isEmpty())
        throw error(AssessmentPolicyError.ASSIGNMENT_CLASSROOM_EMPTY, "classroomId");
    } else {
      if (c.enrollmentIds().isEmpty() || c.enrollmentIds().size() > 500)
        throw error(AssessmentPolicyError.ASSIGNMENT_RECIPIENT_NOT_ELIGIBLE, "enrollmentIds");
      Map<UUID, UUID> resolved =
          classrooms.resolveEnrollments(tenant, c.classroomId(), c.enrollmentIds());
      Set<UUID> seen = new HashSet<>();
      List<String> invalid =
          IntStream.range(0, c.enrollmentIds().size())
              .filter(
                  i ->
                      !resolved.containsKey(c.enrollmentIds().get(i))
                          || !seen.add(c.enrollmentIds().get(i)))
              .mapToObj(i -> "enrollmentIds/" + i)
              .toList();
      if (!invalid.isEmpty())
        throw new AssignmentRecipientsException(
            AssessmentPolicyError.ASSIGNMENT_RECIPIENT_NOT_ELIGIBLE, invalid);
      recipients =
          c.enrollmentIds().stream()
              .map(e -> new AssessmentAssignment.Recipient(e, resolved.get(e)))
              .toList();
    }
    Set<UUID> duplicates =
        assignments.existingRecipients(
            tenant,
            assessment,
            recipients.stream().map(AssessmentAssignment.Recipient::studentId).toList());
    if (!duplicates.isEmpty())
      throw AssignmentRecipientsException.duplicate(c.targetType(), recipients, duplicates);
    if (c.kind() == AssignmentKind.SUPPLEMENTARY) {
      Set<UUID> visible = concepts.visible(tenant, c.conceptIds()).keySet();
      List<String> missing =
          IntStream.range(0, c.conceptIds().size())
              .filter(i -> !visible.contains(c.conceptIds().get(i)))
              .mapToObj(i -> "conceptIds/" + i)
              .toList();
      if (!missing.isEmpty())
        throw new AssignmentRecipientsException(
            AssessmentPolicyError.ASSIGNMENT_CONCEPT_NOT_FOUND, missing);
      if (coverage(tenant, p, c.conceptIds()).empty())
        throw error(AssessmentPolicyError.ASSIGNMENT_DIAGNOSTIC_SCOPE_UNCOVERED, "conceptIds");
    }
    AssessmentAssignment a =
        new AssessmentAssignment(
            id,
            tenant.tenantId(),
            assessment,
            c.publicationId(),
            c.classroomId(),
            c.kind(),
            c.targetType(),
            c.groupLabel(),
            c.opensAt().truncatedTo(ChronoUnit.MICROS),
            c.closesAt().truncatedTo(ChronoUnit.MICROS),
            recipients,
            c.conceptIds(),
            c.kind() == AssignmentKind.SUPPLEMENTARY ? tenant.accountId() : null,
            c.kind() == AssignmentKind.SUPPLEMENTARY ? now : null,
            tenant.accountId(),
            now);
    assignments.save(tenant, a);
    events.publish(tenant, a);
    return new Result(a, true);
  }

  @Override
  @Transactional(readOnly = true)
  public List<AssignmentView> list(TenantContext t, UUID assessment) {
    authorization.requireAssignmentRead(t);
    reader
        .find(t, assessment)
        .orElseThrow(() -> error(AssessmentPolicyError.ASSESSMENT_NOT_FOUND, null));
    return views(t, assignments.findForAssessment(t, assessment));
  }

  @Override
  @Transactional(readOnly = true)
  public AssignmentView get(TenantContext t, UUID assessment, UUID id) {
    authorization.requireAssignmentRead(t);
    return views(
            t,
            List.of(
                assignments
                    .find(t, id)
                    .filter(a -> a.assessmentId().equals(assessment))
                    .orElseThrow(() -> error(AssessmentPolicyError.ASSIGNMENT_NOT_FOUND, null))))
        .getFirst();
  }

  @Override
  @Transactional(readOnly = true)
  public DiagnosticScopeView diagnosticScope(TenantContext t, UUID assessment, UUID id) {
    authorization.requireAssignmentRead(t);
    AssessmentAssignment assignment =
        assignments
            .find(t, id)
            .filter(a -> a.assessmentId().equals(assessment))
            .orElseThrow(() -> error(AssessmentPolicyError.ASSIGNMENT_NOT_FOUND, null));
    classrooms.requireReadable(t, assignment.classroomId());
    if (assignment.kind() != AssignmentKind.SUPPLEMENTARY)
      throw error(AssessmentPolicyError.ASSIGNMENT_NOT_FOUND, null);
    AssessmentPublication publication =
        publications
            .find(t, assignment.publicationId())
            .filter(p -> p.assessmentId().equals(assessment))
            .orElseThrow(() -> error(AssessmentPolicyError.ASSIGNMENT_NOT_FOUND, null));
    return new DiagnosticScopeView(
        assignment,
        coverage(t, publication, assignment.conceptIds()),
        concepts.visible(t, assignment.conceptIds()));
  }

  private DiagnosticScopeCoverage coverage(
      TenantContext tenant, AssessmentPublication publication, List<UUID> conceptIds) {
    List<ItemRef> items =
        publication.items().stream()
            .map(item -> new ItemRef(item.questionId(), item.questionVersion()))
            .toList();
    return DiagnosticScopeCoverage.of(
        conceptIds, publishedItemConcepts.conceptIdsByQuestion(tenant, publication.id(), items));
  }

  private List<AssignmentView> views(TenantContext t, List<AssessmentAssignment> rows) {
    Map<UUID, List<CurrentEnrollment>> current = new HashMap<>();
    for (UUID classroomId :
        rows.stream().map(AssessmentAssignment::classroomId).distinct().toList())
      classrooms.requireReadable(t, classroomId);
    for (AssessmentAssignment a : rows)
      if (a.targetType() == AssignmentTargetType.CLASSROOM)
        current.computeIfAbsent(a.classroomId(), id -> classrooms.currentEnrollments(t, id));
    Set<UUID> students =
        current.values().stream()
            .flatMap(Collection::stream)
            .map(e -> e.studentId())
            .collect(Collectors.toSet());
    Set<UUID> received =
        students.isEmpty()
            ? Set.of()
            : assignments.existingRecipients(t, rows.getFirst().assessmentId(), students);
    return rows.stream()
        .map(
            a ->
                new AssignmentView(
                    a,
                    a.targetType() == AssignmentTargetType.CLASSROOM
                        ? current.get(a.classroomId()).stream()
                            .filter(e -> !received.contains(e.studentId()))
                            .map(e -> e.enrollmentId())
                            .toList()
                        : List.of()))
        .toList();
  }

  private static AssessmentPolicyException error(AssessmentPolicyError e, String f) {
    return new AssessmentPolicyException(e, f);
  }
}
