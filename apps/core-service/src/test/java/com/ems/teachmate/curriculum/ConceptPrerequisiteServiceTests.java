package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import com.ems.teachmate.curriculum.application.port.out.*;
import com.ems.teachmate.curriculum.application.query.ConceptReference;
import com.ems.teachmate.curriculum.application.query.ConceptReferenceSource;
import com.ems.teachmate.curriculum.application.service.ConceptPrerequisiteService;
import com.ems.teachmate.curriculum.application.service.CurriculumAccess;
import com.ems.teachmate.curriculum.domain.exception.*;
import com.ems.teachmate.curriculum.domain.model.*;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class ConceptPrerequisiteServiceTests {
  private static final Instant NOW = Instant.parse("2026-11-14T00:00:00Z");
  private final TenantContext tenant =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "test");
  private final ConceptStore concepts = mock(ConceptStore.class);
  private final ConceptPrerequisiteStore edges = mock(ConceptPrerequisiteStore.class);
  private final ConceptReferenceStore references = mock(ConceptReferenceStore.class);
  private final CurriculumChangeStore changes = mock(CurriculumChangeStore.class);
  private final SubjectStore subjects = mock(SubjectStore.class);
  private final RbacStore rbac = mock(RbacStore.class);
  private final Subject subject =
      Subject.create(tenant.tenantId(), "Toán", "11", null, tenant.accountId(), NOW);
  private final Topic chapter = Topic.createChapter(subject, "Chương", 0, tenant.accountId(), NOW);
  private final Topic lesson = Topic.createLesson(chapter, "Bài", 0, tenant.accountId(), NOW);
  private final Concept a = Concept.create(lesson, "A", null, 0, tenant.accountId(), NOW);
  private final Concept b = Concept.create(lesson, "B", null, 1, tenant.accountId(), NOW);
  private final ConceptPrerequisiteService service =
      new ConceptPrerequisiteService(
          concepts,
          edges,
          references,
          changes,
          new CurriculumAccess(rbac, subjects),
          Clock.fixed(NOW, ZoneOffset.UTC));

  @BeforeEach
  void setup() {
    when(rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CONTENT_AUTHOR"))
        .thenReturn(true);
    when(subjects.findForUpdateByConcept(tenant, b.id())).thenReturn(Optional.of(subject));
    when(subjects.findForUpdateByConcept(tenant, a.id())).thenReturn(Optional.of(subject));
    when(concepts.findById(tenant, a.id())).thenReturn(Optional.of(a));
    when(concepts.findById(tenant, b.id())).thenReturn(Optional.of(b));
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void requiresAuthorBeforeLookingUpAnyResource(boolean add) {
    when(rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CONTENT_AUTHOR"))
        .thenReturn(false);
    assertThatThrownBy(() -> act(add)).isInstanceOf(CurriculumAccessDeniedException.class);
    verifyNoInteractions(subjects, concepts, edges, changes);
  }

  @Test
  void addsAfterLockingAndRecordsExactlyOneChangeOnB() {
    service.add(tenant, b.id(), a.id(), null);
    InOrder order = inOrder(subjects, concepts, edges, changes);
    order.verify(edges).lockGraph(tenant);
    order.verify(subjects).findForUpdateByConcept(tenant, b.id());
    order.verify(concepts).findById(tenant, b.id());
    order.verify(subjects).findForUpdateByConcept(tenant, a.id());
    order.verify(concepts).findById(tenant, a.id());
    order.verify(edges).exists(tenant, a.id(), b.id());
    order.verify(edges).countPrerequisites(tenant, b.id());
    order.verify(edges).leadsTo(tenant, b.id(), a.id());
    order
        .verify(edges)
        .add(
            tenant,
            new ConceptPrerequisite(
                tenant.tenantId(),
                subject.id(),
                subject.id(),
                a.id(),
                b.id(),
                tenant.accountId(),
                NOW));
    assertLog(CurriculumChangeAction.PREREQUISITE_ADDED);
  }

  @Test
  void addsPlatformWithoutLockingItsSubjectOrSearchingForACycle() {
    ConceptReference platform = platformReference(true);
    when(references.selectablePlatformRelease(List.of(platform.conceptId())))
        .thenReturn(List.of(platform));

    service.add(tenant, b.id(), platform.conceptId(), "PLATFORM");

    InOrder order = inOrder(edges, subjects, references);
    order.verify(edges).lockGraph(tenant);
    order.verify(subjects).findForUpdateByConcept(tenant, b.id());
    order.verify(references).selectablePlatformRelease(List.of(platform.conceptId()));
    order.verify(edges).platformExists(tenant, platform.conceptId(), b.id());
    order.verify(edges).countPrerequisites(tenant, b.id());
    order
        .verify(edges)
        .addPlatform(
            tenant,
            new PlatformConceptPrerequisite(
                tenant.tenantId(),
                subject.id(),
                platform.conceptId(),
                b.id(),
                tenant.accountId(),
                NOW));
    verify(subjects, never()).findForUpdateByConcept(tenant, platform.conceptId());
    verify(edges, never()).leadsTo(any(), any(), any());
    assertLog(CurriculumChangeAction.PREREQUISITE_ADDED, platform.conceptId(), platform.name());
  }

  @Test
  void distinguishesHistoricalFromUnknownPlatformIdsUsingOnlyPublishedReferences() {
    ConceptReference historical = platformReference(false);
    UUID unknown = UUID.randomUUID();
    when(references.platformReleaseLabels(List.of(historical.conceptId())))
        .thenReturn(List.of(historical));

    assertThatThrownBy(() -> service.add(tenant, b.id(), historical.conceptId(), "PLATFORM"))
        .isInstanceOfSatisfying(
            CurriculumConflictException.class,
            e ->
                assertThat(e.errorCode())
                    .isEqualTo(CurriculumErrorCode.PREREQUISITE_CONCEPT_ARCHIVED));
    assertThatThrownBy(() -> service.add(tenant, b.id(), unknown, "PLATFORM"))
        .isInstanceOf(CurriculumNotFoundException.class);
    verify(edges, never()).addPlatform(any(), any());
    verifyNoInteractions(changes);
  }

  @Test
  void removesHistoricalPlatformLinkUsingPublishedName() {
    ConceptReference platform = platformReference(false);
    when(edges.platformExists(tenant, platform.conceptId(), b.id())).thenReturn(true);
    when(references.platformReleaseLabels(List.of(platform.conceptId())))
        .thenReturn(List.of(platform));

    service.remove(tenant, b.id(), platform.conceptId());

    verify(edges).removePlatform(tenant, platform.conceptId(), b.id());
    verify(concepts, never()).findById(tenant, platform.conceptId());
    assertLog(CurriculumChangeAction.PREREQUISITE_REMOVED, platform.conceptId(), platform.name());
  }

  private static ConceptReference platformReference(boolean selectable) {
    return new ConceptReference(
        UUID.randomUUID(),
        "Đạo hàm",
        "Toán",
        "Chương",
        "Bài",
        ConceptReferenceSource.PLATFORM,
        selectable);
  }

  @Test
  void rejectsMissingPrerequisiteBeforeAnyLookup() {
    assertThatThrownBy(() -> service.add(tenant, b.id(), null, null))
        .isInstanceOfSatisfying(
            InvalidCurriculumDataException.class,
            exception -> {
              assertThat(exception.errorCode())
                  .isEqualTo(CurriculumErrorCode.PREREQUISITE_REQUIRED);
              assertThat(exception.field()).isEqualTo("/prerequisiteId");
            });
    verify(rbac).hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CONTENT_AUTHOR");
    verifyNoInteractions(subjects, concepts, edges, changes);
  }

  @Test
  void rejectsSelfBeforeCheckingTheGraph() {
    assertThatThrownBy(() -> service.add(tenant, b.id(), b.id(), null))
        .isInstanceOfSatisfying(
            InvalidCurriculumDataException.class,
            e -> {
              assertThat(e.errorCode()).isEqualTo(CurriculumErrorCode.PREREQUISITE_SELF);
              assertThat(e.field()).isEqualTo("/prerequisiteId");
            });
    verifyNoInteractions(subjects, concepts, edges, changes);
  }

  private Subject crossSubjectPrerequisite(boolean archived) {
    Subject other = Subject.create(tenant.tenantId(), "Lý", "11", null, tenant.accountId(), NOW);
    Topic otherLesson =
        Topic.createLesson(
            Topic.createChapter(other, "Chương", 0, tenant.accountId(), NOW),
            "Bài",
            0,
            tenant.accountId(),
            NOW);
    Concept cross =
        new Concept(
            a.id(),
            a.workspaceId(),
            other.id(),
            otherLesson.id(),
            a.name(),
            a.description(),
            a.sortOrder(),
            a.status(),
            a.createdBy(),
            a.createdAt(),
            a.updatedAt());
    when(concepts.findById(tenant, a.id())).thenReturn(Optional.of(cross));
    when(subjects.findForUpdateByConcept(tenant, a.id()))
        .thenReturn(Optional.of(archived ? other.archive(NOW) : other));
    return other;
  }

  @Test
  void addsAcrossSubjectsLockingGraphThenBothSubjects() {
    Subject other = crossSubjectPrerequisite(false);
    act(true);
    InOrder order = inOrder(edges, subjects, concepts);
    order.verify(edges).lockGraph(tenant);
    order.verify(subjects).findForUpdateByConcept(tenant, b.id());
    order.verify(subjects).findForUpdateByConcept(tenant, a.id());
    order.verify(concepts).findById(tenant, a.id());
    verify(edges)
        .add(
            tenant,
            new ConceptPrerequisite(
                tenant.tenantId(),
                subject.id(),
                other.id(),
                a.id(),
                b.id(),
                tenant.accountId(),
                NOW));
    assertLog(CurriculumChangeAction.PREREQUISITE_ADDED);
  }

  @Test
  void rejectsArchivedPrerequisiteSubject() {
    crossSubjectPrerequisite(true);
    conflict(CurriculumErrorCode.PREREQUISITE_SUBJECT_ARCHIVED);
  }

  @Test
  void rejectsCycleThroughTwoSubjects() {
    crossSubjectPrerequisite(false);
    when(edges.leadsTo(tenant, b.id(), a.id())).thenReturn(true);
    conflict(CurriculumErrorCode.PREREQUISITE_CYCLE);
  }

  @Test
  void removesWhenPrerequisiteSubjectIsArchived() {
    crossSubjectPrerequisite(true);
    when(edges.exists(tenant, a.id(), b.id())).thenReturn(true);
    act(false);
    InOrder order = inOrder(edges, subjects);
    order.verify(edges).lockGraph(tenant);
    order.verify(subjects).findForUpdateByConcept(tenant, b.id());
    verify(subjects, never()).findForUpdateByConcept(tenant, a.id());
    verify(edges).remove(tenant, a.id(), b.id());
    assertLog(CurriculumChangeAction.PREREQUISITE_REMOVED);
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void hidesMissingOrCrossWorkspaceConcepts(boolean missingA) {
    if (missingA)
      when(subjects.findForUpdateByConcept(tenant, a.id())).thenReturn(Optional.empty());
    else when(concepts.findById(tenant, b.id())).thenReturn(Optional.empty());
    assertThatThrownBy(() -> act(true)).isInstanceOf(CurriculumNotFoundException.class);
    verify(edges).lockGraph(tenant);
    verify(edges, never()).add(any(), any());
    verifyNoInteractions(changes);
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void rejectsEitherArchivedConcept(boolean archiveA) {
    when(concepts.findById(tenant, archiveA ? a.id() : b.id()))
        .thenReturn(Optional.of((archiveA ? a : b).archive(NOW)));
    conflict(CurriculumErrorCode.PREREQUISITE_CONCEPT_ARCHIVED);
    verify(edges).lockGraph(tenant);
    verify(edges, never()).add(any(), any());
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void rejectsArchivedSubjectForBothWrites(boolean add) {
    when(subjects.findForUpdateByConcept(tenant, b.id()))
        .thenReturn(Optional.of(subject.archive(NOW)));
    assertThatThrownBy(() -> act(add))
        .isInstanceOfSatisfying(
            CurriculumConflictException.class,
            e -> assertThat(e.errorCode()).isEqualTo(CurriculumErrorCode.SUBJECT_ARCHIVED));
    verify(edges).lockGraph(tenant);
    verifyNoInteractions(concepts, changes);
  }

  @Test
  void rejectsDuplicate() {
    when(edges.exists(tenant, a.id(), b.id())).thenReturn(true);
    conflict(CurriculumErrorCode.PREREQUISITE_DUPLICATE);
    verify(edges, never()).countPrerequisites(any(), any());
  }

  @Test
  void rejectsTwentyExistingPrerequisites() {
    when(edges.countPrerequisites(tenant, b.id())).thenReturn(20);
    conflict(CurriculumErrorCode.PREREQUISITE_LIMIT);
    verify(edges, never()).leadsTo(any(), any(), any());
  }

  @Test
  void rejectsAPathBackToThePrerequisite() {
    // The persistence test covers a real three-edge path; this test verifies its use by the
    // service.
    when(edges.leadsTo(tenant, b.id(), a.id())).thenReturn(true);
    conflict(CurriculumErrorCode.PREREQUISITE_CYCLE);
  }

  @Test
  void removesEvenWhenBothConceptsAreArchivedAndRecordsThePrerequisite() {
    when(concepts.findById(tenant, a.id())).thenReturn(Optional.of(a.archive(NOW)));
    when(concepts.findById(tenant, b.id())).thenReturn(Optional.of(b.archive(NOW)));
    when(edges.exists(tenant, a.id(), b.id())).thenReturn(true);
    act(false);
    verify(edges).remove(tenant, a.id(), b.id());
    assertLog(CurriculumChangeAction.PREREQUISITE_REMOVED);
  }

  @Test
  void missingRelationshipReturnsNotFoundWithoutMutation() {
    assertThatThrownBy(() -> act(false)).isInstanceOf(CurriculumNotFoundException.class);
    verify(edges, never()).remove(any(), any(), any());
    verifyNoInteractions(changes);
  }

  @ParameterizedTest
  @ValueSource(strings = {"0", "11", "abc", "", "2147483648"})
  void rejectsInvalidChainDepthBeforeLookup(String depth) {
    assertThatThrownBy(() -> service.chain(tenant, b.id(), "UPSTREAM", depth))
        .isInstanceOfSatisfying(
            InvalidCurriculumDataException.class,
            e -> {
              assertThat(e.errorCode()).isEqualTo(CurriculumErrorCode.PREREQUISITE_CHAIN_INVALID);
              assertThat(e.field()).isEqualTo("/depth");
            });
    verifyNoInteractions(concepts, edges);
  }

  @Test
  void rejectsInvalidDirectionAndHidesForeignConcepts() {
    assertThatThrownBy(() -> service.chain(tenant, b.id(), "SIDEWAYS", "1"))
        .isInstanceOfSatisfying(
            InvalidCurriculumDataException.class,
            e -> assertThat(e.field()).isEqualTo("/direction"));
    when(concepts.findById(tenant, b.id())).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.direct(tenant, b.id()))
        .isInstanceOf(CurriculumNotFoundException.class);
    assertThatThrownBy(() -> service.chain(tenant, b.id(), "UPSTREAM", "1"))
        .isInstanceOf(CurriculumNotFoundException.class);
    verifyNoInteractions(edges);
  }

  @Test
  void readsArchivedConceptsWithoutAuthorPermissionAndUsesDepthDefaults() {
    when(concepts.findById(tenant, b.id())).thenReturn(Optional.of(b.archive(NOW)));
    service.direct(tenant, b.id());
    service.chain(tenant, b.id(), "UPSTREAM", null);
    service.chain(tenant, b.id(), "DOWNSTREAM", "10");
    verify(edges, times(2)).chain(tenant, b.id(), true, 1);
    verify(edges).chain(tenant, b.id(), false, 1);
    verify(edges).chain(tenant, b.id(), false, 10);
    verifyNoInteractions(rbac, subjects);
  }

  private void conflict(CurriculumErrorCode code) {
    assertThatThrownBy(() -> act(true))
        .isInstanceOfSatisfying(
            CurriculumConflictException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    verify(edges, never()).add(any(), any());
    verifyNoInteractions(changes);
  }

  private void act(boolean add) {
    if (add) service.add(tenant, b.id(), a.id(), null);
    else service.remove(tenant, b.id(), a.id());
  }

  private void assertLog(CurriculumChangeAction action) {
    assertLog(action, a.id(), a.name());
  }

  private void assertLog(CurriculumChangeAction action, UUID relatedId, String relatedName) {
    ArgumentCaptor<List<CurriculumChange>> captured = ArgumentCaptor.captor();
    verify(changes).append(eq(tenant), captured.capture());
    assertThat(captured.getValue()).hasSize(1);
    CurriculumChange log = captured.getValue().getFirst();
    assertThat(log.nodeId()).isEqualTo(b.id());
    assertThat(log.subjectId()).isEqualTo(subject.id());
    assertThat(log.relatedNodeId()).isEqualTo(relatedId);
    assertThat(log.relatedName()).isEqualTo(relatedName);
    assertThat(log.action()).isEqualTo(action);
    assertThat(log.actorId()).isEqualTo(tenant.accountId());
    assertThat(log.occurredAt()).isEqualTo(NOW);
  }
}
