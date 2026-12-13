package com.ems.teachmate.analytics.application.service;

import com.ems.teachmate.analytics.application.port.in.StudentTwinQuery;
import com.ems.teachmate.analytics.application.port.out.MaturityPolicySource;
import com.ems.teachmate.analytics.application.port.out.StudentTwinStore;
import com.ems.teachmate.analytics.application.port.out.StudentTwinStore.ConceptLabel;
import com.ems.teachmate.analytics.domain.exception.StudentTwinError;
import com.ems.teachmate.analytics.domain.exception.StudentTwinException;
import com.ems.teachmate.analytics.domain.model.ConceptEvidence;
import com.ems.teachmate.analytics.domain.model.ConceptTwinState;
import com.ems.teachmate.analytics.domain.model.ConceptTwinState.Estimate;
import com.ems.teachmate.analytics.domain.model.MaturityPolicy;
import com.ems.teachmate.analytics.domain.model.TwinScope;
import com.ems.teachmate.analytics.domain.service.MaturityClassifier;
import com.ems.teachmate.classroom.application.port.in.ClassroomAccess;
import com.ems.teachmate.classroom.application.port.in.StudentEnrollmentUseCase;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class StudentTwinQueryService implements StudentTwinQuery {
  private final AccountLookupUseCase accounts;
  private final ClassroomAccess classrooms;
  private final StudentEnrollmentUseCase enrollments;
  private final StudentTwinStore store;
  private final MaturityPolicySource policies;
  private final Clock clock;

  @Override
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public StudentTwinView get(TenantContext tenant, UUID classroomId, UUID enrollmentId) {
    if (accounts.activeAccount(tenant.accountId()).isEmpty()
        || !accounts.hasEffectivePermission(
            tenant.accountId(), tenant.tenantId(), "LEARNER_ANALYTICS_READ")) {
      throw new StudentTwinException(StudentTwinError.STUDENT_TWIN_ACCESS_DENIED);
    }
    classrooms.requireAnalyticsReadable(tenant, classroomId);
    UUID student =
        enrollments
            .studentOfEnrollment(tenant, classroomId, enrollmentId)
            .orElseThrow(() -> new StudentTwinException(StudentTwinError.STUDENT_TWIN_NOT_FOUND));
    TwinScope scope = new TwinScope(tenant.tenantId(), classroomId, student);
    Map<UUID, List<ConceptEvidence>> evidence =
        store.evidenceFor(scope, Set.of()).stream()
            .collect(Collectors.groupingBy(ConceptEvidence::conceptId));
    List<ConceptTwinState> history = store.stateHistory(scope);
    Map<UUID, List<ConceptTwinState>> states =
        history.stream().collect(Collectors.groupingBy(ConceptTwinState::conceptId));
    Map<UUID, ConceptLabel> labels = new LinkedHashMap<>();
    for (ConceptLabel label : store.classroomConcepts(tenant.tenantId(), classroomId)) {
      labels.put(label.id(), label);
    }
    evidence.forEach(
        (id, timeline) -> {
          ConceptEvidence latest = timeline.getFirst();
          labels.putIfAbsent(id, new ConceptLabel(id, latest.conceptName(), latest.subjectName()));
        });
    MaturityPolicy policy = policies.current();
    Instant now = clock.instant();
    List<Concept> concepts =
        labels.values().stream()
            .map(
                label ->
                    concept(
                        label,
                        evidence.getOrDefault(label.id(), List.of()),
                        states.getOrDefault(label.id(), List.of()),
                        policy,
                        now))
            .toList();
    String name = accounts.accountDisplayNames(List.of(student)).get(student);
    Instant asOf =
        history.stream()
            .map(ConceptTwinState::computedAt)
            .max(Comparator.naturalOrder())
            .orElse(null);
    return new StudentTwinView(
        new Student(student, name),
        classroomId,
        enrollmentId,
        new Policy(policy.version(), policy.configured()),
        asOf,
        concepts);
  }

  private static Concept concept(
      ConceptLabel label,
      List<ConceptEvidence> rows,
      List<ConceptTwinState> states,
      MaturityPolicy policy,
      Instant now) {
    Estimate estimate = MaturityClassifier.classify(rows, policy, now);
    return new Concept(
        label.id(),
        label.name(),
        label.subjectName(),
        estimate.maturity(),
        estimate.masteryEstimate(),
        estimate.attemptCount(),
        estimate.validItemCount(),
        rows.isEmpty() ? null : rows.getFirst().observedAt(),
        rows.stream().map(ConceptEvidence::sourceType).distinct().toList(),
        states.stream()
            .map(
                s ->
                    new StatePoint(
                        s.asOf(),
                        s.estimate().maturity(),
                        s.policyVersion(),
                        s.estimate().attemptCount()))
            .toList(),
        rows.stream().map(StudentTwinQueryService::evidenceView).toList());
  }

  private static Evidence evidenceView(ConceptEvidence row) {
    return new Evidence(
        row.attemptId(),
        row.assignmentId(),
        row.sourceType(),
        row.assignmentKind(),
        row.observedAt(),
        row.itemCount(),
        row.answeredCount(),
        row.unansweredCount(),
        row.pendingReviewCount(),
        row.earnedScore(),
        row.maxScore(),
        row.quality(),
        row.policyVersion());
  }
}
